// SPDX-License-Identifier: Apache-2.0
package org.lineageos.aperture.processing;
import org.opencv.core.*;
import org.opencv.imgcodecs.Imgcodecs;
import org.opencv.imgproc.Imgproc;
import java.util.*;

/** Mild edge-preserving luma/chroma denoising. No sharpening or synthetic detail. */
public final class NoiseReductionEngine {
    public static byte[] reduce(byte[] jpeg) {
        System.loadLibrary("opencv_java4");Core.setNumThreads(2);
        MatOfByte input=new MatOfByte(jpeg),encoded=new MatOfByte();
        Mat bgr=new Mat(),ycc=new Mat(),filtered=new Mat(),small=new Mat(),chroma=new Mat();
        List<Mat> channels=new ArrayList<>();
        long start=android.os.SystemClock.elapsedRealtime();
        try {
            bgr.release();
            bgr=Imgcodecs.imdecode(input,Imgcodecs.IMREAD_COLOR | Imgcodecs.IMREAD_IGNORE_ORIENTATION);
            if(bgr.empty())throw new IllegalArgumentException("Invalid JPEG");
            // A12 full-resolution remosaic is 48 MP; avoid excessive memory use there.
            if(bgr.total()>16000000L)throw new IllegalArgumentException("Noise reduction supports up to 16 MP");
            Imgproc.cvtColor(bgr,ycc,Imgproc.COLOR_BGR2YCrCb);Core.split(ycc,channels);
            Imgproc.bilateralFilter(channels.get(0),filtered,5,8,2);
            filtered.copyTo(channels.get(0));
            for(int i=1;i<3;i++) {
                Imgproc.resize(channels.get(i),small,new Size(),.5,.5,Imgproc.INTER_AREA);
                Imgproc.bilateralFilter(small,chroma,5,14,2);
                Imgproc.resize(chroma,channels.get(i),ycc.size(),0,0,Imgproc.INTER_LINEAR);
            }
            Core.merge(channels,ycc);Imgproc.cvtColor(ycc,bgr,Imgproc.COLOR_YCrCb2BGR);
            if(!Imgcodecs.imencode(".jpg",bgr,encoded))throw new IllegalStateException("JPEG encode failed");
            android.util.Log.i("ApertureNoise","Filtered "+bgr.cols()+"x"+bgr.rows()+" elapsedMs="+(android.os.SystemClock.elapsedRealtime()-start));
            return encoded.toArray();
        } finally {
            input.release();encoded.release();bgr.release();ycc.release();filtered.release();small.release();chroma.release();for(Mat m:channels)m.release();
        }
    }
}
