// SPDX-License-Identifier: Apache-2.0
package org.lineageos.aperture.processing;
import android.hardware.camera2.*;
import android.hardware.camera2.params.OutputConfiguration;
import android.media.Image;
import android.media.ImageReader;
import android.graphics.ImageFormat;
import android.os.Handler;
import android.os.HandlerThread;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.*;
final class FramePairCapture {
    public static final class Pair { public byte[] main, auxiliary; public TotalCaptureResult result; public long timestamp; }
    private final Pair pair = new Pair();
    private final CountDownLatch done = new CountDownLatch(1);
    private volatile Throwable failure;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private ImageReader[] readers = new ImageReader[2];
    private Handler handler;
    private boolean requested;
    private final Runnable stillTask=this::still;
    private boolean illuminate;
    private boolean automaticLight;
    private volatile boolean closed;
    private android.hardware.camera2.params.MeteringRectangle[] focusRegions;
    private boolean afRegions, aeRegions;

    private long timestamp = -1;
    private void ready() { if (pair.result != null && pair.main != null && pair.auxiliary != null) done.countDown(); }
    private CaptureRequest.Builder request(int template) throws CameraAccessException {
        CaptureRequest.Builder request = camera.createCaptureRequest(template);
        for (ImageReader reader : readers) request.addTarget(reader.getSurface());
        request.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
        request.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
        if (illuminate) request.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH);
        request.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
        if (afRegions) request.set(CaptureRequest.CONTROL_AF_REGIONS, focusRegions);
        if (aeRegions) request.set(CaptureRequest.CONTROL_AE_REGIONS, focusRegions);
        request.set(new CaptureRequest.Key<Integer>("samsung.android.control.shootingMode", Integer.class), 21);
        request.set(new CaptureRequest.Key<Integer>("samsung.android.control.bokehBlurStrength", Integer.class), 5);
        return request;
    }
    private void still() {
        if (requested || closed) return; requested = true;
        try {
            session.capture(request(CameraDevice.TEMPLATE_STILL_CAPTURE).build(), new CameraCaptureSession.CaptureCallback() {
                @Override public void onCaptureStarted(CameraCaptureSession s, CaptureRequest r, long time, long frame) { timestamp = time; pair.timestamp = time; }
                @Override public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest r, TotalCaptureResult result) {
                    pair.result = result; ready();
                }
                @Override public void onCaptureFailed(CameraCaptureSession s, CaptureRequest r, CaptureFailure error) { failure = new IllegalStateException("Still failed: " + error.getReason()); done.countDown(); }
            }, handler);
        } catch (Throwable error) { failure = error; done.countDown(); }
    }
    private static byte[] nv21(Image image) {
        int width=image.getWidth(), height=image.getHeight(), count=width*height;
        byte[] data=new byte[count+count/2]; Image.Plane[] p=image.getPlanes();
        ByteBuffer y=p[0].getBuffer().duplicate(), u=p[1].getBuffer().duplicate(), v=p[2].getBuffer().duplicate();
        if (p[0].getPixelStride()!=1) throw new IllegalStateException("Y pixel stride");
        for(int row=0;row<height;row++){y.position(row*p[0].getRowStride());y.get(data,row*width,width);}
        int us=p[1].getPixelStride(),vs=p[2].getPixelStride();byte[] ur=new byte[(width/2-1)*us+1],vr=new byte[(width/2-1)*vs+1];
        for(int row=0;row<height/2;row++){u.position(row*p[1].getRowStride());u.get(ur);v.position(row*p[2].getRowStride());v.get(vr);for(int col=0;col<width/2;col++){int pos=count+row*width+col*2;data[pos]=vr[col*vs];data[pos+1]=ur[col*us];}}
        return data;
    }
    public static Pair capture(CameraManager manager, int flash, double focusX, double focusY,
            android.os.CancellationSignal cancellation) throws Exception {
        int mainWidth=4000, mainHeight=3000, auxWidth=1600, auxHeight=1200;
        int[] widths={mainWidth,auxWidth}, heights={mainHeight,auxHeight};
        FramePairCapture capture=new FramePairCapture(); capture.illuminate=flash==2; capture.automaticLight=flash==1;
        CameraCharacteristics characteristics=manager.getCameraCharacteristics("0");
        android.graphics.Rect active=characteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
        Integer maxAf=characteristics.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AF);
        Integer maxAe=characteristics.get(CameraCharacteristics.CONTROL_MAX_REGIONS_AE);
        capture.afRegions=maxAf!=null && maxAf>0; capture.aeRegions=maxAe!=null && maxAe>0;
        if(active!=null) {
            int fw=active.width()/10, fh=active.height()/10;
            int fx=active.left+(int)(Math.max(.1,Math.min(.9,focusX))*active.width());
            int fy=active.top+(int)(Math.max(.1,Math.min(.9,focusY))*active.height());
            capture.focusRegions=new android.hardware.camera2.params.MeteringRectangle[]{new android.hardware.camera2.params.MeteringRectangle(fx-fw/2,fy-fh/2,fw,fh,1000)};
        } else { capture.afRegions=false; capture.aeRegions=false; }
        cancellation.throwIfCanceled(); HandlerThread thread=new HandlerThread("A12DepthCapture");thread.start();capture.handler=new Handler(thread.getLooper());
        cancellation.setOnCancelListener(()->{ capture.closed=true; capture.failure=new android.os.OperationCanceledException(); capture.done.countDown();
            if(capture.session!=null)capture.session.close(); if(capture.camera!=null)capture.camera.close(); });
        try {
            List<OutputConfiguration> outputs=new ArrayList<>(); String[] ids={"0","52"};
            for(int index=0;index<2;index++){
                final int which=index;
                capture.readers[index]=ImageReader.newInstance(widths[index],heights[index],ImageFormat.YUV_420_888,4);
                capture.readers[index].setOnImageAvailableListener(reader->{try(Image image=reader.acquireNextImage()){
                    if(image==null || capture.timestamp<0 || image.getTimestamp()!=capture.timestamp)return;
                    byte[] pixels=nv21(image);if(which==0)capture.pair.main=pixels;else capture.pair.auxiliary=pixels;capture.ready();
                }catch(Throwable error){capture.failure=error;capture.done.countDown();}},capture.handler);
                OutputConfiguration output=new OutputConfiguration(capture.readers[index].getSurface());output.setPhysicalCameraId(ids[index]);outputs.add(output);
            }
            manager.openCamera("23",new CameraDevice.StateCallback(){
                @Override public void onOpened(CameraDevice camera){if(capture.closed){camera.close();return;}capture.camera=camera;try{camera.createCaptureSessionByOutputConfigurations(outputs,new CameraCaptureSession.StateCallback(){
                    @Override public void onConfigured(CameraCaptureSession session){if(capture.closed){session.close();return;}capture.session=session;try{
                    long previewStarted=android.os.SystemClock.elapsedRealtime();
                    session.setRepeatingRequest(capture.request(CameraDevice.TEMPLATE_PREVIEW).build(),new CameraCaptureSession.CaptureCallback(){
                        @Override public void onCaptureCompleted(CameraCaptureSession session,CaptureRequest request,TotalCaptureResult result){
                            if(!capture.automaticLight || capture.illuminate || capture.requested || capture.closed || android.os.SystemClock.elapsedRealtime()-previewStarted<1000)return;
                            Integer ae=result.get(CaptureResult.CONTROL_AE_STATE), iso=result.get(CaptureResult.SENSOR_SENSITIVITY);
                            Long exposure=result.get(CaptureResult.SENSOR_EXPOSURE_TIME);
                            if((ae!=null && ae==CaptureResult.CONTROL_AE_STATE_FLASH_REQUIRED) || (iso!=null && iso>=600 && exposure!=null && exposure>=20000000L)) {
                                capture.illuminate=true; capture.handler.removeCallbacks(capture.stillTask);
                                try{session.setRepeatingRequest(capture.request(CameraDevice.TEMPLATE_PREVIEW).build(),null,capture.handler);capture.handler.postDelayed(capture.stillTask,1800);}
                                catch(Throwable error){capture.failure=error;capture.done.countDown();}
                            }
                        }
                    },capture.handler); capture.handler.postDelayed(capture.stillTask,2300);
                }catch(Throwable error){capture.failure=error;capture.done.countDown();}}
                    @Override public void onConfigureFailed(CameraCaptureSession session){capture.failure=new IllegalStateException("Configuration failed");capture.done.countDown();}
                },capture.handler);}catch(Throwable error){capture.failure=error;capture.done.countDown();}}
                @Override public void onDisconnected(CameraDevice camera){capture.failure=new IllegalStateException("Disconnected");capture.done.countDown();}
                @Override public void onError(CameraDevice camera,int code){capture.failure=new IllegalStateException("Camera error "+code);capture.done.countDown();}
            },capture.handler);
            if(!capture.done.await(25,TimeUnit.SECONDS))throw new IllegalStateException("Physical still timeout");
            if(capture.failure!=null)throw new IllegalStateException("Capture failed",capture.failure);
            return capture.pair;
        } finally {
            capture.closed=true; cancellation.setOnCancelListener(null); capture.handler.removeCallbacksAndMessages(null);
            if(capture.session!=null)capture.session.close();if(capture.camera!=null)capture.camera.close();for(ImageReader reader:capture.readers)if(reader!=null)reader.close();thread.quitSafely();thread.join(2000);
        }
    }
}
