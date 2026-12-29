// SPDX-License-Identifier: Apache-2.0
import android.content.Context;
import android.content.ContextWrapper;
import android.hardware.camera2.*;
import android.graphics.YuvImage;
import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.os.Looper;
import java.nio.file.*;
import java.io.FileOutputStream;

/** Capture real main/depth still buffers through public Camera2; no Samsung APK or SDK. */
public final class CameraPairProbe {
    public static void main(String[] args) {
        try {
            if (android.os.Process.myUid()!=2000) throw new SecurityException("Run as adb shell");
            Looper.prepareMainLooper();
            Class<?> activityThread=Class.forName("android.app.ActivityThread");
            Object thread=activityThread.getMethod("systemMain").invoke(null);
            Context system=(Context)activityThread.getMethod("getSystemContext").invoke(thread);
            Context base=system.createPackageContext("com.android.shell",0);
            Context shell=new ContextWrapper(base){
                @Override public String getOpPackageName(){return "com.android.shell";}
                @Override public android.content.AttributionSource getAttributionSource(){
                    return new android.content.AttributionSource.Builder(android.os.Process.myUid()).setPackageName("com.android.shell").build();
                }
            };
            if(shell.checkSelfPermission(android.Manifest.permission.CAMERA)!=0)throw new SecurityException("CAMERA not granted");
            java.lang.reflect.Constructor<CameraManager> constructor=CameraManager.class.getDeclaredConstructor(Context.class);
            constructor.setAccessible(true);CameraManager manager=constructor.newInstance(shell);
            int mw=Integer.parseInt(args[1]),mh=Integer.parseInt(args[2]),aw=Integer.parseInt(args[3]),ah=Integer.parseInt(args[4]);
            Path output=Paths.get(args[0]);Files.createDirectories(output);
            FramePairCapture.Pair pair=FramePairCapture.capture(manager,mw,mh,aw,ah,args.length>5 && Boolean.parseBoolean(args[5]));
            Files.write(output.resolve("main.nv21"),pair.main);Files.write(output.resolve("depth.nv21"),pair.auxiliary);
            byte[] calibration=manager.getCameraCharacteristics("23").get(new CameraCharacteristics.Key<byte[]>("samsung.android.logicalMultiCamera.dualCalibration",byte[].class));
            if(calibration!=null)Files.write(output.resolve("calibration.bin"),calibration);
            String report="PAIR_CAPTURE_PASS main="+mw+"x"+mh+" bytes="+pair.main.length+" depth="+aw+"x"+ah+" bytes="+pair.auxiliary.length
                +" timestamp="+pair.timestamp+" iso="+pair.result.get(CaptureResult.SENSOR_SENSITIVITY)+" af="+pair.result.get(CaptureResult.CONTROL_AF_STATE)
                +" flashState="+pair.result.get(CaptureResult.FLASH_STATE)+" physicalIds="+pair.result.getPhysicalCameraResults().keySet()+"\n";
            for(java.util.Map.Entry<String,CaptureResult> entry:pair.result.getPhysicalCameraResults().entrySet())report+="PHYSICAL "+entry.getKey()+" timestamp="+entry.getValue().get(CaptureResult.SENSOR_TIMESTAMP)+" iso="+entry.getValue().get(CaptureResult.SENSOR_SENSITIVITY)+" exposureNs="+entry.getValue().get(CaptureResult.SENSOR_EXPOSURE_TIME)+"\n";
            Files.write(output.resolve("report.txt"),report.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            byte[][] pixels={pair.main,pair.auxiliary};int[] widths={mw,aw},heights={mh,ah};
            for(int i=0;i<2;i++)try(FileOutputStream file=new FileOutputStream(output.resolve(i==0?"main.jpg":"depth.jpg").toFile())){
                if(!new YuvImage(pixels[i],ImageFormat.NV21,widths[i],heights[i],null).compressToJpeg(new Rect(0,0,widths[i],heights[i]),95,file))throw new IllegalStateException("JPEG export failed");
            }
            System.out.print(report);System.exit(0);
        }catch(Throwable error){error.printStackTrace(System.out);System.exit(1);}
    }
}
