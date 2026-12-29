// SPDX-License-Identifier: Apache-2.0
import android.content.*;
import android.hardware.camera2.*;
import android.hardware.camera2.params.*;
import android.media.*;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.graphics.YuvImage;
import android.os.*;
import java.util.*;
import java.util.concurrent.*;
import java.nio.*;
import java.nio.file.*;
import java.io.*;

/** Own Camera2 feasibility probe. Uses the real shell UID/permission; changes no policy. */
public final class CameraFusionProbe {
 static Context context() throws Exception {
  if(android.os.Process.myUid()!=2000)throw new SecurityException("Run as adb shell");
  Looper.prepareMainLooper();Class<?> type=Class.forName("android.app.ActivityThread");
  Object thread=type.getMethod("systemMain").invoke(null);
  Context system=(Context)type.getMethod("getSystemContext").invoke(thread);
  Context base=system.createPackageContext("com.android.shell",0);
  Context shell=new ContextWrapper(base){
   @Override public String getOpPackageName(){return "com.android.shell";}
   @Override public android.content.AttributionSource getAttributionSource(){return new android.content.AttributionSource.Builder(android.os.Process.myUid()).setPackageName("com.android.shell").build();}
  };
  if(shell.checkSelfPermission(android.Manifest.permission.CAMERA)!=0)throw new SecurityException("CAMERA not granted");
  return shell;
 }
 static CameraManager manager(Context context)throws Exception {
  java.lang.reflect.Constructor<CameraManager> constructor=CameraManager.class.getDeclaredConstructor(Context.class);constructor.setAccessible(true);return constructor.newInstance(context);
 }
 static void inventory(CameraManager manager)throws Exception {
  System.out.println("CONCURRENT_SETS "+manager.getConcurrentCameraIds());
  for(String id:manager.getCameraIdList()){
   CameraCharacteristics c=manager.getCameraCharacteristics(id);
   System.out.println("CAMERA "+id+" physical="+c.getPhysicalCameraIds()+" flash="+c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE)+" timestampSource="+c.get(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE));
   for(CameraCharacteristics.Key<?> key:c.getKeys())if(key.getName().toLowerCase(java.util.Locale.ROOT).matches(".*(calib|lens.pose|lens.distortion).*")){
    Object value=c.get(key);if(value==null)continue;
    String description=value.getClass().isArray()?value.getClass().getComponentType()+"["+java.lang.reflect.Array.getLength(value)+"]":value.toString();
    System.out.println("GEOMETRY "+id+" "+key.getName()+"="+description);
   }
  }
  List<ImageReader> readers=new ArrayList<>();Map<String,SessionConfiguration> configurations=new HashMap<>();
  try{
   for(String id:new String[]{"0","50"}){
    ImageReader reader=ImageReader.newInstance(640,480,ImageFormat.YUV_420_888,2);readers.add(reader);
    configurations.put(id,new SessionConfiguration(SessionConfiguration.SESSION_REGULAR,Collections.singletonList(new OutputConfiguration(reader.getSurface())),Runnable::run,new CameraCaptureSession.StateCallback(){public void onConfigured(CameraCaptureSession s){}public void onConfigureFailed(CameraCaptureSession s){}}));
   }
   try{System.out.println("CONCURRENT_0_50_640_YUV "+manager.isConcurrentSessionConfigurationSupported(configurations));}catch(Exception error){System.out.println("CONCURRENT_QUERY "+error);}
  }finally{for(ImageReader reader:readers)reader.close();}
  HandlerThread thread=new HandlerThread("FusionInventory");thread.start();
  CameraManager.TorchCallback callback=new CameraManager.TorchCallback(){
   @Override public void onTorchModeChanged(String id,boolean enabled){System.out.println("TORCH "+id+" available=true enabled="+enabled);}
   @Override public void onTorchModeUnavailable(String id){System.out.println("TORCH "+id+" available=false");}
  };
  manager.registerTorchCallback(callback,new Handler(thread.getLooper()));Thread.sleep(500);manager.unregisterTorchCallback(callback);thread.quitSafely();thread.join(1000);
 }
 static byte[] nv21(Image image){
  int width=image.getWidth(),height=image.getHeight(),count=width*height;byte[] data=new byte[count*3/2];Image.Plane[] p=image.getPlanes();
  for(int plane=0;plane<3;plane++){
   ByteBuffer buffer=p[plane].getBuffer().duplicate();int rows=plane==0?height:height/2,cols=plane==0?width:width/2;
   for(int y=0;y<rows;y++)for(int x=0;x<cols;x++){
    int target=plane==0?y*width+x:count+y*width+x*2+(plane==1?1:0);
    data[target]=buffer.get(y*p[plane].getRowStride()+x*p[plane].getPixelStride());
   }
  }
  return data;
 }
 static final class ConcurrentCapture {
  final CameraDevice[] cameras=new CameraDevice[2];final CameraCaptureSession[] sessions=new CameraCaptureSession[2];final ImageReader[] readers=new ImageReader[2];
  final byte[][] pixels=new byte[2][];final long[] timestamps=new long[2];final int[] frames=new int[2];final TotalCaptureResult[] results=new TotalCaptureResult[2];
  final CountDownLatch opened=new CountDownLatch(2),saved=new CountDownLatch(2);volatile Throwable failure;volatile boolean closed;Handler handler;
  void fail(Throwable error){if(failure==null)failure=error;opened.countDown();opened.countDown();saved.countDown();saved.countDown();}
  void run(CameraManager manager,Path output,int fps)throws Exception{
   HandlerThread thread=new HandlerThread("FusionConcurrent");thread.start();handler=new Handler(thread.getLooper());
   try{
    String[] ids={"0","50"};
    for(int i=0;i<2;i++){
     final int index=i;
     java.util.List<CaptureRequest.Key<?>> keys=manager.getCameraCharacteristics(ids[i]).getAvailableSessionKeys();
     System.out.println("FPS_SESSION_SUPPORTED "+ids[i]+" "+(keys!=null && keys.contains(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE)));
     readers[i]=ImageReader.newInstance(640,480,ImageFormat.YUV_420_888,4);
     readers[i].setOnImageAvailableListener(reader->{try(Image image=reader.acquireLatestImage()){
      if(image==null)return;frames[index]++;if(frames[index]>=20 && pixels[index]==null){pixels[index]=nv21(image);timestamps[index]=image.getTimestamp();saved.countDown();}
     }catch(Throwable error){fail(error);}},handler);
     manager.openCamera(ids[i],new CameraDevice.StateCallback(){
      @Override public void onOpened(CameraDevice camera){if(closed){camera.close();return;}cameras[index]=camera;System.out.println("OPEN "+ids[index]);opened.countDown();}
      @Override public void onDisconnected(CameraDevice camera){camera.close();fail(new IllegalStateException("DISCONNECTED "+ids[index]));}
      @Override public void onError(CameraDevice camera,int code){camera.close();fail(new IllegalStateException("OPEN_ERROR "+ids[index]+" code="+code));}
     },handler);
    }
    if(!opened.await(10,TimeUnit.SECONDS))throw new IllegalStateException("Open timeout");if(failure!=null)throw new IllegalStateException("Concurrent open failed",failure);
    for(int i=0;i<2;i++){
     final int index=i;
     CaptureRequest.Builder initial=cameras[i].createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
     initial.addTarget(readers[i].getSurface());initial.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,new android.util.Range<Integer>(fps,fps));
     SessionConfiguration configuration=new SessionConfiguration(SessionConfiguration.SESSION_REGULAR,
      Collections.singletonList(new OutputConfiguration(readers[i].getSurface())),handler::post,new CameraCaptureSession.StateCallback(){
      @Override public void onConfigured(CameraCaptureSession session){if(closed){session.close();return;}sessions[index]=session;
       try{CaptureRequest.Builder request=cameras[index].createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);request.addTarget(readers[index].getSurface());request.set(CaptureRequest.CONTROL_MODE,CaptureRequest.CONTROL_MODE_AUTO);request.set(CaptureRequest.CONTROL_AE_MODE,CaptureRequest.CONTROL_AE_MODE_ON);request.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,new android.util.Range<Integer>(fps,fps));
        if(index==0)request.set(CaptureRequest.CONTROL_AF_MODE,CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
        session.setRepeatingRequest(request.build(),new CameraCaptureSession.CaptureCallback(){@Override public void onCaptureCompleted(CameraCaptureSession s,CaptureRequest q,TotalCaptureResult r){results[index]=r;}},handler);
       }catch(Throwable error){fail(error);}}
      @Override public void onConfigureFailed(CameraCaptureSession session){fail(new IllegalStateException("CONFIGURE_FAILED "+ids[index]));}
     });
     configuration.setSessionParameters(initial.build());cameras[i].createCaptureSession(configuration);
    }
    if(!saved.await(15,TimeUnit.SECONDS))throw new IllegalStateException("Frame timeout "+Arrays.toString(frames));if(failure!=null)throw new IllegalStateException("Concurrent streams failed",failure);
    Files.createDirectories(output);
    for(int i=0;i<2;i++){
     Files.write(output.resolve(ids[i]+".nv21"),pixels[i]);
     try(OutputStream out=Files.newOutputStream(output.resolve(ids[i]+".jpg"))){new YuvImage(pixels[i],ImageFormat.NV21,640,480,null).compressToJpeg(new Rect(0,0,640,480),95,out);}
     System.out.println("FRAMES "+ids[i]+" count="+frames[i]+" timestamp="+timestamps[i]+" iso="+(results[i]==null?null:results[i].get(CaptureResult.SENSOR_SENSITIVITY)));
    }
    System.out.println("CONCURRENT_CAPTURE_PASS timestampDeltaNs="+Math.abs(timestamps[0]-timestamps[1]));
   }finally{closed=true;for(CameraCaptureSession s:sessions)if(s!=null)s.close();for(CameraDevice c:cameras)if(c!=null)c.close();for(ImageReader r:readers)if(r!=null)r.close();thread.quitSafely();thread.join(2000);}
  }
 }
 static final class SingleCapture {
  CameraDevice camera;CameraCaptureSession session;ImageReader preview,jpeg;Handler handler;
  final CountDownLatch done=new CountDownLatch(2),released=new CountDownLatch(1);
  volatile Throwable failure;volatile boolean closed;byte[] pixels;TotalCaptureResult result;
  void fail(Throwable error){failure=error;done.countDown();done.countDown();}
  CaptureRequest.Builder request(int template)throws Exception{
   CaptureRequest.Builder request=camera.createCaptureRequest(template);request.addTarget(preview.getSurface());
   if(template==CameraDevice.TEMPLATE_STILL_CAPTURE)request.addTarget(jpeg.getSurface());
   request.set(CaptureRequest.CONTROL_MODE,CaptureRequest.CONTROL_MODE_AUTO);request.set(CaptureRequest.CONTROL_AE_MODE,CaptureRequest.CONTROL_AE_MODE_ON);request.set(CaptureRequest.FLASH_MODE,CaptureRequest.FLASH_MODE_OFF);
   request.set(CaptureRequest.JPEG_ORIENTATION,0);request.set(CaptureRequest.JPEG_QUALITY,(byte)97);
   if(camera.getId().equals("0"))request.set(CaptureRequest.CONTROL_AF_MODE,CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
   return request;
  }
  void run(CameraManager manager,String id,int width,int height,Path output)throws Exception{
   HandlerThread thread=new HandlerThread("FusionSequential"+id);thread.start();handler=new Handler(thread.getLooper());
   try{
    preview=ImageReader.newInstance(640,480,ImageFormat.YUV_420_888,3);
    preview.setOnImageAvailableListener(r->{try(Image image=r.acquireLatestImage()){}},handler);
    jpeg=ImageReader.newInstance(width,height,ImageFormat.JPEG,2);
    jpeg.setOnImageAvailableListener(r->{try(Image image=r.acquireNextImage()){
     if(image==null || pixels!=null)return;ByteBuffer bytes=image.getPlanes()[0].getBuffer();pixels=new byte[bytes.remaining()];bytes.get(pixels);done.countDown();
    }catch(Throwable error){fail(error);}},handler);
    manager.openCamera(id,new CameraDevice.StateCallback(){
     @Override public void onOpened(CameraDevice device){if(closed){device.close();return;}camera=device;
      try{camera.createCaptureSession(Arrays.asList(preview.getSurface(),jpeg.getSurface()),new CameraCaptureSession.StateCallback(){
       @Override public void onConfigured(CameraCaptureSession captureSession){if(closed){captureSession.close();return;}session=captureSession;
        try{session.setRepeatingRequest(request(CameraDevice.TEMPLATE_PREVIEW).build(),null,handler);
         handler.postDelayed(()->{if(closed)return;try{session.capture(request(CameraDevice.TEMPLATE_STILL_CAPTURE).build(),new CameraCaptureSession.CaptureCallback(){
          @Override public void onCaptureCompleted(CameraCaptureSession s,CaptureRequest q,TotalCaptureResult r){result=r;done.countDown();}
          @Override public void onCaptureFailed(CameraCaptureSession s,CaptureRequest q,CaptureFailure f){fail(new IllegalStateException("Still failed "+id+" "+f.getReason()));}
         },handler);}catch(Throwable error){fail(error);}},2000);
        }catch(Throwable error){fail(error);}}
       @Override public void onConfigureFailed(CameraCaptureSession s){fail(new IllegalStateException("Configure failed "+id));}
      },handler);}catch(Throwable error){fail(error);}}
     @Override public void onError(CameraDevice device,int code){device.close();fail(new IllegalStateException("Open error "+id+" "+code));}
     @Override public void onDisconnected(CameraDevice device){device.close();fail(new IllegalStateException("Disconnected "+id));}
     @Override public void onClosed(CameraDevice device){released.countDown();}
    },handler);
    if(!done.await(20,TimeUnit.SECONDS))throw new IllegalStateException("Sequential capture timeout "+id);
    if(failure!=null)throw new IllegalStateException("Sequential capture failed "+id,failure);
    Files.createDirectories(output);Files.write(output.resolve(id+".jpg"),pixels);
    String report="SEQUENTIAL_CAPTURE "+id+" size="+width+"x"+height+" bytes="+pixels.length+" timestamp="+result.get(CaptureResult.SENSOR_TIMESTAMP)
     +" iso="+result.get(CaptureResult.SENSOR_SENSITIVITY)+" exposure="+result.get(CaptureResult.SENSOR_EXPOSURE_TIME)+" af="+result.get(CaptureResult.CONTROL_AF_STATE)+" flash="+result.get(CaptureResult.FLASH_STATE)+"\n";
    Files.write(output.resolve(id+"-report.txt"),report.getBytes(java.nio.charset.StandardCharsets.UTF_8));System.out.print(report);
   }finally{closed=true;handler.removeCallbacksAndMessages(null);if(session!=null)session.close();if(camera!=null){camera.close();released.await(2,TimeUnit.SECONDS);}if(preview!=null)preview.close();if(jpeg!=null)jpeg.close();thread.quitSafely();thread.join(1000);}
  }
 }
 static void sequential(CameraManager manager,Path output,int width,int height)throws Exception {
  SingleCapture main=new SingleCapture(),wide=new SingleCapture();main.run(manager,"0",width,height,output);wide.run(manager,"50",2576,1932,output);
  System.out.println("SEQUENTIAL_PAIR_PASS intervalNs="+(wide.result.get(CaptureResult.SENSOR_TIMESTAMP)-main.result.get(CaptureResult.SENSOR_TIMESTAMP)));
 }
 static void torch(CameraManager manager)throws Exception {
  HandlerThread thread=new HandlerThread("FusionTorch");thread.start();
  CountDownLatch enabled=new CountDownLatch(1);
  CameraManager.TorchCallback callback=new CameraManager.TorchCallback(){@Override public void onTorchModeChanged(String id,boolean on){System.out.println("TORCH_EVENT "+id+" enabled="+on);if(id.equals("23") && on)enabled.countDown();}};
  manager.registerTorchCallback(callback,new Handler(thread.getLooper()));
  boolean requested=false;
  try {manager.setTorchMode("23",true);requested=true;System.out.println("TORCH_REQUEST_ACCEPTED callback="+enabled.await(2,TimeUnit.SECONDS));Thread.sleep(3000);}
  finally{try{if(requested)manager.setTorchMode("23",false);}finally{manager.unregisterTorchCallback(callback);thread.quitSafely();thread.join(1000);}}
 }
 public static void main(String[] args){try{
  CameraManager manager=manager(context());
  boolean ready=false;
  for(int attempt=0;attempt<40;attempt++){
   java.util.List<String> ids=java.util.Arrays.asList(manager.getCameraIdList());
   if(ids.contains("0") && ids.contains("50")){ready=true;break;}
   Thread.sleep(300);
  }
  if(!ready)throw new IllegalStateException("Provider did not register 0 and 50 in time");
  if(args.length==0 || args[0].equals("inventory"))inventory(manager);else if(args[0].equals("concurrent"))new ConcurrentCapture().run(manager,Paths.get(args[1]),args.length>2?Integer.parseInt(args[2]):30);else if(args[0].equals("sequential"))sequential(manager,Paths.get(args[1]),args.length>2?Integer.parseInt(args[2]):4000,args.length>3?Integer.parseInt(args[3]):3000);else if(args[0].equals("torch"))torch(manager);else throw new IllegalArgumentException("Unknown mode");
  System.exit(0);
 }catch(Throwable error){error.printStackTrace(System.out);System.exit(1);}}
}
