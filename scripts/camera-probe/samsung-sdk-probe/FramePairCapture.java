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
public final class FramePairCapture {
    public static final class Pair { public byte[] main, auxiliary; public TotalCaptureResult result; public long timestamp; }
    private final Pair pair = new Pair();
    private final CountDownLatch done = new CountDownLatch(1);
    private volatile Throwable failure;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private ImageReader[] readers = new ImageReader[2];
    private Handler handler;
    private boolean requested;
    private boolean illuminate;
    private long timestamp = -1;
    private void ready() { if (pair.result != null && pair.main != null && pair.auxiliary != null) done.countDown(); }
    private CaptureRequest.Builder request(int template) throws CameraAccessException {
        CaptureRequest.Builder request = camera.createCaptureRequest(template);
        for (ImageReader reader : readers) request.addTarget(reader.getSurface());
        request.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
        request.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
        if (illuminate) request.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH);
        request.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
        request.set(new CaptureRequest.Key<Integer>("samsung.android.control.shootingMode", Integer.class), 21);
        request.set(new CaptureRequest.Key<Integer>("samsung.android.control.bokehBlurStrength", Integer.class), 5);
        return request;
    }
    private void still() {
        if (requested) return; requested = true;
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
    public static Pair capture(CameraManager manager, int width, int height) throws Exception {
        return capture(manager,width,height,width,height);
    }
    public static Pair capture(CameraManager manager, int mainWidth, int mainHeight, int auxWidth, int auxHeight) throws Exception {
        return capture(manager,mainWidth,mainHeight,auxWidth,auxHeight,false);
    }
    public static Pair capture(CameraManager manager, int mainWidth, int mainHeight, int auxWidth, int auxHeight, boolean illuminate) throws Exception {
        int[] widths={mainWidth,auxWidth}, heights={mainHeight,auxHeight};
        FramePairCapture capture=new FramePairCapture(); capture.illuminate=illuminate; HandlerThread thread=new HandlerThread("A12SdkCapture");thread.start();capture.handler=new Handler(thread.getLooper());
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
                @Override public void onOpened(CameraDevice camera){capture.camera=camera;try{camera.createCaptureSessionByOutputConfigurations(outputs,new CameraCaptureSession.StateCallback(){
                    @Override public void onConfigured(CameraCaptureSession session){capture.session=session;try{session.setRepeatingRequest(capture.request(CameraDevice.TEMPLATE_PREVIEW).build(),null,capture.handler);capture.handler.postDelayed(capture::still,2000);}catch(Throwable error){capture.failure=error;capture.done.countDown();}}
                    @Override public void onConfigureFailed(CameraCaptureSession session){capture.failure=new IllegalStateException("Configuration failed");capture.done.countDown();}
                },capture.handler);}catch(Throwable error){capture.failure=error;capture.done.countDown();}}
                @Override public void onDisconnected(CameraDevice camera){capture.failure=new IllegalStateException("Disconnected");capture.done.countDown();}
                @Override public void onError(CameraDevice camera,int code){capture.failure=new IllegalStateException("Camera error "+code);capture.done.countDown();}
            },capture.handler);
            if(!capture.done.await(25,TimeUnit.SECONDS))throw new IllegalStateException("Physical still timeout");
            if(capture.failure!=null)throw new IllegalStateException("Capture failed",capture.failure);
            return capture.pair;
        } finally {
            if(capture.session!=null)capture.session.close();if(capture.camera!=null)capture.camera.close();for(ImageReader reader:capture.readers)if(reader!=null)reader.close();thread.quitSafely();thread.join(2000);
        }
    }
}
