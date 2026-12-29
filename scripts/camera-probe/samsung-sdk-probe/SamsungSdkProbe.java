import dalvik.system.DexClassLoader;
import java.lang.reflect.*;
public class SamsungSdkProbe {
    public static void main(String[] args) throws Exception {
        ClassLoader loader = new DexClassLoader(args[0], args[1] + "/cache", args[1] + "/lib64:/vendor/lib64:/system/lib64", SamsungSdkProbe.class.getClassLoader());
        if (args.length > 2 && (args[2].equals("construct") || args[2].equals("initialize") || (args[2].equals("capture") || args[2].equals("process")))) {
            try {
                if (android.os.Process.myUid() != 2000) throw new SecurityException("Run only as adb shell");
                android.os.Looper.prepareMainLooper();
                Class<?> activityThread = Class.forName("android.app.ActivityThread");
                Object thread = activityThread.getMethod("systemMain").invoke(null);
                android.content.Context context = (android.content.Context)activityThread.getMethod("getSystemContext").invoke(thread);
                android.content.Context shellBase = context.createPackageContext("com.android.shell", 0);
                context = new android.content.ContextWrapper(shellBase) {
                    @Override public String getOpPackageName() { return "com.android.shell"; }
                    @Override public android.content.AttributionSource getAttributionSource() {
                        return new android.content.AttributionSource.Builder(android.os.Process.myUid()).setPackageName("com.android.shell").build();
                    }
                };
                System.out.println("CLIENT package=" + context.getOpPackageName() + " uid=" + android.os.Process.myUid()
                    + " cameraPermission=" + context.checkSelfPermission(android.Manifest.permission.CAMERA));
                if (context.checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                    throw new SecurityException("Shell camera permission is not granted");
                Constructor<android.hardware.camera2.CameraManager> managerConstructor = android.hardware.camera2.CameraManager.class.getDeclaredConstructor(android.content.Context.class);
                managerConstructor.setAccessible(true);
                android.hardware.camera2.CameraManager manager = managerConstructor.newInstance(context);
                Class<?> capType = Class.forName("com.samsung.android.camera.core2.CamCapability", true, loader);
                Object capability = capType.getConstructor(android.hardware.camera2.CameraManager.class, String.class).newInstance(manager, "23");
                for (String method : new String[] {"getSamsungLogicalMultiCameraDualCalibration", "getSamsung23LogicalMultiCameraDualCalibration"}) {
                    byte[] data = (byte[])capType.getMethod(method).invoke(capability);
                    System.out.println("CALIBRATION " + method + " bytes=" + (data == null ? 0 : data.length));
                }
                Class<?> nativeType = Class.forName("com.samsung.android.camera.core2.node.NativeNode", true, loader);
                Method loadLibrary = nativeType.getDeclaredMethod("loadLibrary"); loadLibrary.setAccessible(true); loadLibrary.invoke(null);
                Field libraryThread = nativeType.getDeclaredField("mLoadLibraryThread"); libraryThread.setAccessible(true);
                Thread loading = (Thread)libraryThread.get(null); if (loading != null) loading.join(10000);
                Field converters = nativeType.getDeclaredField("TypeConverters"); converters.setAccessible(true);
                System.out.println("TYPE_CONVERTERS " + ((java.util.Map<?,?>)converters.get(null)).size());
                System.out.println("NATIVE_LIBRARY_JOINED");
                Class<?> paramType = Class.forName("com.samsung.android.camera.core2.node.dualBokeh.DualBokehNodeBase$DualBokehInitParam", true, loader);
                Object parameter = paramType.getConstructor(Integer.class, capType, android.content.Context.class).newInstance(0, capability, context);
                Class<?> callbackType = Class.forName("com.samsung.android.camera.core2.node.dualBokeh.DualBokehNodeBase$NodeCallback", false, loader);
                Object callback = Proxy.newProxyInstance(loader, new Class<?>[] {callbackType}, (proxy, method, values) -> {
                    System.out.println("CALLBACK " + method.getName() + " " + java.util.Arrays.deepToString(values));
                    if (method.getReturnType() == boolean.class) return false;
                    if (method.getReturnType() == int.class) return 0;
                    return null;
                });
                Class<?> nodeType = Class.forName("com.samsung.android.camera.core2.node.dualBokeh.samsung.v1.SecDualBokehNode", true, loader);
                Object node = nodeType.getConstructor(paramType, callbackType).newInstance(parameter, callback);
                System.out.println("CONSTRUCTED " + node.getClass().getName());
                if (args[2].equals("initialize") || (args[2].equals("capture") || args[2].equals("process"))) {
                    nodeType.getMethod("initialize", boolean.class, boolean.class).invoke(node, true, false);
                    Object initialized = nodeType.getMethod("isInitialized").invoke(node);
                    System.out.println("SDK_INITIALIZED " + initialized);
                    if (!Boolean.TRUE.equals(initialized)) throw new IllegalStateException("Node did not initialize");
                    if ((args[2].equals("capture") || args[2].equals("process"))) {
                        FramePairCapture.Pair pair = FramePairCapture.capture(manager, 1440, 1080);
                        System.out.println("SDK_CAPTURED main=" + pair.main.length + " aux=" + pair.auxiliary.length + " timestamp=" + pair.timestamp);
                        System.out.println("SDK_CAPTURE_RESULT iso=" + pair.result.get(android.hardware.camera2.CaptureResult.SENSOR_SENSITIVITY)
                            + " physicalIds=" + pair.result.getPhysicalCameraResults().keySet());
                        if (args[2].equals("process")) {
                        Class<?> infoType = Class.forName("com.samsung.android.camera.core2.util.ImageInfo", true, loader);
                        Class<?> strideType = Class.forName("com.samsung.android.camera.core2.util.StrideInfo", true, loader);
                        Class<?> bufferType = Class.forName("com.samsung.android.camera.core2.util.ImageBuffer", true, loader);
                        Class<?> extraType = Class.forName("com.samsung.android.camera.core2.ExtraBundle", true, loader);
                        Class<?> directType = Class.forName("com.samsung.android.camera.core2.util.DirectBuffer", true, loader);
                        Method loadDirect = directType.getDeclaredMethod("loadLibrary"); loadDirect.setAccessible(true); loadDirect.invoke(null);
                        Object extra = extraType.getConstructor().newInstance();
                        nodeType.getMethod("setMaxInputCount",int.class).invoke(node,2);
                        nodeType.getMethod("setMaxYuvInputCount",int.class).invoke(node,2);
                        Object picturePort = nodeType.getField("INPUTPORT_PICTURE").get(node);
                        Method submitPicture = picturePort.getClass().getDeclaredMethod("set",Object.class,extraType);
                        submitPicture.setAccessible(true);
                        Object output = null;
                        java.util.List<Object> inputs = new java.util.ArrayList<>();
                        java.nio.file.Files.write(java.nio.file.Paths.get(args[1],"sdk-bokeh-main.nv21"),pair.main);
                        java.nio.file.Files.write(java.nio.file.Paths.get(args[1],"sdk-bokeh-auxiliary.nv21"),pair.auxiliary);
                        java.nio.file.Files.deleteIfExists(java.nio.file.Paths.get(args[1],"sdk-bokeh-output.nv21"));
                        for (int sensor = 0; sensor < 2; sensor++) {
                            android.util.Size size = new android.util.Size(1440,1080);
                            Object stride = strideType.getConstructor(android.util.Size.class,int.class,int.class).newInstance(size,1440,1080);
                            Object info = infoType.getConstructor(android.util.Size.class,int.class,long.class,android.hardware.camera2.TotalCaptureResult.class,strideType)
                                .newInstance(size,35,pair.timestamp,pair.result,stride);
                            infoType.getMethod("setPhysicalId",String.class).invoke(info,sensor == 0 ? "0" : "52");
                            byte[] data = sensor == 0 ? pair.main : pair.auxiliary;
                            Object buffer = bufferType.getMethod("allocate",int.class,infoType).invoke(null,data.length,info);
                            inputs.add(buffer);
                            java.nio.ByteBuffer bytes = (java.nio.ByteBuffer)bufferType.getMethod("rentByteBuffer").invoke(buffer);
                            bytes.clear(); bytes.put(data); bytes.rewind();
                            bufferType.getMethod("returnByteBuffer",java.nio.ByteBuffer.class).invoke(buffer,bytes);
                            System.out.println("SDK_PROCESS_INPUT physical=" + (sensor == 0 ? "0" : "52"));
                            output = submitPicture.invoke(picturePort,buffer,extra);
                            System.out.println("SDK_PROCESS_OUTPUT " + output);
                        }
                        if (output == null) throw new IllegalStateException("SDK returned no processed image");
                        if (output != null) {
                            java.nio.ByteBuffer bytes = (java.nio.ByteBuffer)bufferType.getMethod("rentByteBuffer").invoke(output);
                            bytes.rewind(); byte[] data = new byte[bytes.remaining()]; bytes.get(data);
                            bufferType.getMethod("returnByteBuffer",java.nio.ByteBuffer.class).invoke(output,bytes);
                            java.nio.file.Files.write(java.nio.file.Paths.get(args[1],"sdk-bokeh-output.nv21"),data);
                            java.nio.file.Files.write(java.nio.file.Paths.get(args[1],"sdk-bokeh-main.nv21"),pair.main);
                            System.out.println("SDK_OUTPUT_BYTES " + data.length);
                        }
                        }

                    }
                    nodeType.getMethod("deinitialize").invoke(node);
                    System.out.println("SDK_DEINITIALIZED");
                }

                for (Method method : nodeType.getMethods()) if (method.getName().toLowerCase().contains("init") || method.getName().equals("release")) System.out.println("NODE_METHOD " + method);
                nodeType.getMethod("release").invoke(node);
                System.out.println("RELEASED");
            } catch (Throwable error) { error.printStackTrace(System.out); System.exit(1); }
            System.exit(0);
        }
        String[] names = {"com.samsung.android.camera.core2.CamCapability",
            "com.samsung.android.camera.core2.node.dualBokeh.DualBokehNodeBase$DualBokehInitParam",
            "com.samsung.android.camera.core2.node.dualBokeh.samsung.v1.SecDualBokehNode",
            "com.samsung.android.camera.core2.util.ImageBuffer", "com.samsung.android.camera.core2.util.ImageInfo",
            "com.samsung.android.camera.core2.util.DirectBuffer", "com.samsung.android.camera.core2.util.StrideInfo", "com.samsung.android.camera.core2.ExtraBundle", "com.samsung.android.camera.core2.node.NativeNode"};
        for (String name : names) {
            System.out.println("CLASS " + name);
            try {
                Class<?> type = Class.forName(name, false, loader);
                for (Constructor<?> constructor : type.getDeclaredConstructors()) System.out.println("CTOR " + constructor);
                if (name.endsWith("DualBokehInitParam")) for (Field field : type.getDeclaredFields()) System.out.println("FIELD " + field);
                for (Method method : type.getMethods()) {
                    String methodName = method.getName().toLowerCase();
                    if (name.endsWith("ImageBuffer") || name.endsWith("ImageInfo") || name.endsWith("DirectBuffer") || name.endsWith("StrideInfo") || name.endsWith("ExtraBundle") || methodName.contains("init") || methodName.contains("process") || methodName.contains("create")
                            || methodName.contains("camera") || methodName.contains("picture") || methodName.contains("buffer"))
                        System.out.println("METHOD " + method);
                }
            } catch (Throwable error) { error.printStackTrace(System.out); }
        }
    }
}
