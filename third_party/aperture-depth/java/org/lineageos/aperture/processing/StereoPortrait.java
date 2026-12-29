// SPDX-License-Identifier: Apache-2.0
package org.lineageos.aperture.processing;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;
import org.opencv.core.*;
import org.opencv.calib3d.*;
import org.opencv.features2d.*;
import org.opencv.imgproc.Imgproc;
import org.opencv.imgcodecs.Imgcodecs;

/** Experimental stereo portrait from real main/mono images; contains no Samsung application code. */
public final class StereoPortrait {
    public static final class Result {
        public byte[] jpeg, maskPng, disparityPng;
        public double validFraction, focusValidFraction, focusDisparity, epipolarMedian;
        public int matches;
        public long elapsedMs;
    }
    private final List<Mat> mats=new ArrayList<>();
    private <T extends Mat> T keep(T value){mats.add(value);return value;}
    private Mat mat(){return keep(new Mat());}
    private static double value(ByteBuffer calibration,int offset){return calibration.getFloat(offset);}
    private Mat matrix(int rows,int cols,double... values){Mat m=keep(new Mat(rows,cols,CvType.CV_64F));m.put(0,0,values);return m;}
    private Mat color(byte[] nv21,int width,int height){
        if(nv21.length!=width*height*3/2 || width*3!=height*4)throw new IllegalArgumentException("Expected a full 4:3 NV21 image");
        Mat yuv=keep(new Mat(height*3/2,width,CvType.CV_8UC1));yuv.put(0,0,nv21);Mat bgr=mat();Imgproc.cvtColor(yuv,bgr,Imgproc.COLOR_YUV2BGR_NV21);return bgr;
    }
    private static double median(List<Double> values){Collections.sort(values);return values.get(values.size()/2);}
    private byte[] encode(String extension,Mat image){MatOfByte encoded=keep(new MatOfByte());if(!Imgcodecs.imencode(extension,image,encoded))throw new IllegalStateException("Image encode failed");return encoded.toArray();}
    public static Result process(byte[] main,int mainWidth,int mainHeight,byte[] mono,int monoWidth,int monoHeight,byte[] calibration,double focusX,double focusY) {
        StereoPortrait processor=new StereoPortrait();
        try{return processor.run(main,mainWidth,mainHeight,mono,monoWidth,monoHeight,calibration,focusX,focusY);}
        finally{for(Mat m:processor.mats)m.release();}
    }
    private Result run(byte[] main,int mw,int mh,byte[] mono,int dw,int dh,byte[] calibration,double focusX,double focusY){
        long started=System.nanoTime();Core.setNumThreads(2);
        if(calibration==null || calibration.length!=760)throw new IllegalArgumentException("Unsupported A125M calibration layout");
        ByteBuffer cal=ByteBuffer.wrap(calibration).order(ByteOrder.LITTLE_ENDIAN);
        if(value(cal,116)!=1600 || value(cal,120)!=1200 || value(cal,164)!=1600 || value(cal,168)!=1200)throw new IllegalArgumentException("Unexpected calibration dimensions");
        Size size=new Size(640,480);Mat full=color(main,mw,mh),secondary=color(mono,dw,dh);
        Mat[] small={mat(),mat()};Imgproc.resize(full,small[0],size);Imgproc.resize(secondary,small[1],size);
        Mat[] K=new Mat[2],D=new Mat[2];
        for(int i=0;i<2;i++){
            int off=i==0?76:124;double fx=value(cal,off),fy=value(cal,off+4);
            if(fx<500||fx>2500||fy<500||fy>2500)throw new IllegalArgumentException("Invalid calibrated focal length");
            K[i]=matrix(3,3,fx*.4,0,value(cal,off+8)*.4,0,fy*.4,value(cal,off+12)*.4,0,0,1);
            D[i]=matrix(5,1,value(cal,off+20),value(cal,off+24),value(cal,off+32),value(cal,off+36),value(cal,off+28));
        }
        Mat R=mat(),rotation=matrix(3,1,value(cal,172),value(cal,176),value(cal,180));Calib3d.Rodrigues(rotation,R);
        Mat T=matrix(3,1,value(cal,196),value(cal,200),value(cal,204));
        Mat r1=mat(),r2=mat(),p1=mat(),p2=mat(),q=mat();
        Calib3d.stereoRectify(K[0],D[0],K[1],D[1],size,R,T,r1,r2,p1,p2,q,Calib3d.CALIB_ZERO_DISPARITY,0);
        if(Math.abs(p2.get(1,3)[0])<Math.abs(p2.get(0,3)[0]))throw new IllegalArgumentException("Expected vertical A12 stereo baseline");
        Mat[] rect={mat(),mat()},gray={mat(),mat()};Mat[] rs={r1,r2},ps={p1,p2};
        for(int i=0;i<2;i++){
            Mat mx=mat(),my=mat();Calib3d.initUndistortRectifyMap(K[i],D[i],rs[i],ps[i],size,CvType.CV_32FC1,mx,my);
            Imgproc.remap(small[i],rect[i],mx,my,Imgproc.INTER_LINEAR);Imgproc.cvtColor(rect[i],gray[i],Imgproc.COLOR_BGR2GRAY);
        }
        Result result=new Result();
        ORB orb=ORB.create(2000);MatOfKeyPoint points1=keep(new MatOfKeyPoint()),points2=keep(new MatOfKeyPoint());Mat desc1=mat(),desc2=mat(),empty=mat();
        orb.detectAndCompute(gray[0],empty,points1,desc1);orb.detectAndCompute(gray[1],empty,points2,desc2);orb.clear();
        if(desc1.empty()||desc2.empty())throw new IllegalStateException("Not enough texture in the depth image");
        List<MatOfDMatch> matches=new ArrayList<>();BFMatcher matcher=BFMatcher.create(Core.NORM_HAMMING,false);matcher.knnMatch(desc1,desc2,matches,2);matcher.clear();
        KeyPoint[] key1=points1.toArray(),key2=points2.toArray();List<Double> residuals=new ArrayList<>();
        for(MatOfDMatch match:matches){keep(match);DMatch[] pair=match.toArray();if(pair.length==2 && pair[0].distance<.75*pair[1].distance){
            residuals.add(Math.abs(key1[pair[0].queryIdx].pt.x-key2[pair[0].trainIdx].pt.x));
        }}
        result.matches=residuals.size();
        if(result.matches<25)throw new IllegalStateException("Insufficient stereo correspondences: "+result.matches);
        result.epipolarMedian=median(residuals);
        if(result.epipolarMedian>3)throw new IllegalStateException("Stereo alignment is unreliable: "+result.epipolarMedian);
        int turn=p2.get(1,3)[0]<0?Core.ROTATE_90_COUNTERCLOCKWISE:Core.ROTATE_90_CLOCKWISE;
        int undo=turn==Core.ROTATE_90_COUNTERCLOCKWISE?Core.ROTATE_90_CLOCKWISE:Core.ROTATE_90_COUNTERCLOCKWISE;
        Mat left=mat(),right=mat();Core.rotate(gray[0],left,turn);Core.rotate(gray[1],right,turn);
        StereoSGBM stereo=StereoSGBM.create(0,64,5,200,800,1,31,10,80,2,StereoSGBM.MODE_SGBM_3WAY);
        Mat fixed=mat(),disparity=mat();stereo.compute(left,right,fixed);stereo.clear();fixed.convertTo(disparity,CvType.CV_32F,1./16);
        Mat valid=mat();Core.compare(disparity,Scalar.all(0),valid,Core.CMP_GT);result.validFraction=(double)Core.countNonZero(valid)/valid.total();
        if(result.validFraction<.25)throw new IllegalStateException("Depth confidence is low: "+result.validFraction);
        Mat rawDisp=mat(),rawValid=mat();Core.rotate(disparity,rawDisp,undo);Core.rotate(valid,rawValid,undo);
        // Invert rectification by mapping each source pixel through undistortPoints.
        MatOfPoint2f sourcePoints=keep(new MatOfPoint2f()),targetPoints=keep(new MatOfPoint2f());sourcePoints.create(640*480,1,CvType.CV_32FC2);
        float[] grid=new float[640*480*2];for(int y=0;y<480;y++)for(int x=0;x<640;x++){int n=(y*640+x)*2;grid[n]=x;grid[n+1]=y;}sourcePoints.put(0,0,grid);
        Calib3d.undistortPoints(sourcePoints,targetPoints,K[0],D[0],r1,p1);Mat coordinates=keep(targetPoints.reshape(2,480));
        Mat sourceDisp=mat(),sourceValid=mat();Imgproc.remap(rawDisp,sourceDisp,coordinates,empty,Imgproc.INTER_LINEAR);Imgproc.remap(rawValid,sourceValid,coordinates,empty,Imgproc.INTER_NEAREST);
        int cx=(int)(Math.max(.1,Math.min(.9,focusX))*640),cy=(int)(Math.max(.1,Math.min(.9,focusY))*480);
        float[] depths=new float[640*480];byte[] validity=new byte[640*480];sourceDisp.get(0,0,depths);sourceValid.get(0,0,validity);List<Double> focusValues=new ArrayList<>();
        for(int y=cy-30;y<cy+30;y++)for(int x=cx-30;x<cx+30;x++){int n=y*640+x;if(validity[n]!=0&&depths[n]>0)focusValues.add((double)depths[n]);}
        result.focusValidFraction=focusValues.size()/3600.;if(result.focusValidFraction<.3)throw new IllegalStateException("Cannot estimate depth at the focus point");result.focusDisparity=median(focusValues);
        // Depth gives the seeds; main-image color edges refine their contours.
        // Unknown disparities remain probable foreground, rather than invented depth.
        Mat smoothDisp=mat();Imgproc.medianBlur(sourceDisp,smoothDisp,5);
        float[] smooth=new float[640*480];smoothDisp.get(0,0,smooth);
        byte[] farPixels=new byte[640*480],labels=new byte[640*480];
        Arrays.fill(labels,(byte)Imgproc.GC_PR_FGD);
        for(int y=0;y<480;y++)for(int x=0;x<640;x++){
            int n=y*640+x;
            boolean stable=validity[n]!=0 && smooth[n]>0 && Math.abs(smooth[n]-depths[n])<1.5;
            if(validity[n]!=0 && depths[n]<result.focusDisparity-2)labels[n]=(byte)Imgproc.GC_PR_BGD;
            if(stable && smooth[n]<result.focusDisparity-4)farPixels[n]=(byte)255;
        }
        Mat far=keep(new Mat(480,640,CvType.CV_8UC1));far.put(0,0,farPixels);
        Mat kernel=keep(Mat.ones(5,5,CvType.CV_8UC1));Imgproc.morphologyEx(far,far,Imgproc.MORPH_OPEN,kernel);
        Mat components=mat(),stats=mat(),centroids=mat();
        int componentCount=Imgproc.connectedComponentsWithStats(far,components,stats,centroids);
        int[] areas=new int[componentCount*5],ids=new int[640*480];stats.get(0,0,areas);components.get(0,0,ids);
        int backgroundSeeds=0,foregroundSeeds=0;
        for(int y=0;y<480;y++)for(int x=0;x<640;x++){
            int n=y*640+x;
            if(ids[n]>0 && areas[ids[n]*5+Imgproc.CC_STAT_AREA]>=500){labels[n]=(byte)Imgproc.GC_BGD;backgroundSeeds++;}
            boolean stable=validity[n]!=0 && smooth[n]>0 && Math.abs(smooth[n]-depths[n])<1.5;
            if(stable && Math.abs(smooth[n]-result.focusDisparity)<2 && (x-cx)*(x-cx)+(y-cy)*(y-cy)<900){
                labels[n]=(byte)Imgproc.GC_FGD;foregroundSeeds++;
            }
        }
        if(foregroundSeeds<50 || backgroundSeeds<500)throw new IllegalStateException("Insufficient separated foreground/background depth");
        Mat classes=keep(new Mat(480,640,CvType.CV_8UC1));classes.put(0,0,labels);
        Mat bgModel=mat(),fgModel=mat();Imgproc.grabCut(small[0],classes,new Rect(),bgModel,fgModel,3,Imgproc.GC_INIT_WITH_MASK);
        classes.get(0,0,labels);byte[] foreground=new byte[labels.length];
        for(int i=0;i<labels.length;i++)foreground[i]=(labels[i]&1)!=0?(byte)255:0;
        Mat mask8=keep(new Mat(480,640,CvType.CV_8UC1));mask8.put(0,0,foreground);
        Imgproc.morphologyEx(mask8,mask8,Imgproc.MORPH_CLOSE,kernel);
        double foregroundFraction=(double)Core.countNonZero(mask8)/mask8.total();
        if(foregroundFraction<.05 || foregroundFraction>.95)throw new IllegalStateException("No distinct portrait subject/background");
        Mat mask=mat();mask8.convertTo(mask,CvType.CV_32F,1./255);Imgproc.GaussianBlur(mask,mask,new Size(0,0),1.2);
        mask.convertTo(mask8,CvType.CV_8U,255);result.maskPng=encode(".png",mask8);
        Mat disp8=mat();sourceDisp.convertTo(disp8,CvType.CV_8U,255./32);result.disparityPng=encode(".png",disp8);
        Mat backgroundSmall=mat(),background=mat();Imgproc.GaussianBlur(small[0],backgroundSmall,new Size(0,0),9);Imgproc.resize(backgroundSmall,background,full.size());
        Mat alphaFull=mat();Imgproc.resize(mask,alphaFull,full.size());
        Mat inverse=mat();Core.multiply(alphaFull,Scalar.all(-1),inverse);Core.add(inverse,Scalar.all(1),inverse);
        Mat output=mat();Imgproc.blendLinear(full,background,alphaFull,inverse,output);result.jpeg=encode(".jpg",output);result.elapsedMs=(System.nanoTime()-started)/1000000;return result;
    }
}
