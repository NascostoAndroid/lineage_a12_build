package org.lineageos.a12.cameraprobe;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.hardware.camera2.*;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.hardware.camera2.params.OutputConfiguration;
import android.media.Image;
import android.media.ImageReader;
import android.media.MediaRecorder;
import android.media.CamcorderProfile;
import android.media.MediaCodecList;
import android.media.MediaCodecInfo;
import android.media.MediaMetadataRetriever;
import android.graphics.ImageFormat;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Size;
import android.util.Log;
import android.view.WindowManager;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

/** Camera2 smoke test: YUV/JPEG or H.264 recording, with decoded output and a disk report. */
public class CameraProbe extends Activity {
    private Handler handler;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private ImageReader preview, jpeg;
    private final AtomicInteger frames = new AtomicInteger();
    private boolean captured, done, captureResultSeen, photoRequested;
    private boolean focusTest, focusRequested, focusValid;
    private Integer lastFocusState;
    private int sceneMode = -1;
    private String id;
    private TextView text;
    private File report;
    private boolean videoMode;
    private boolean physicalPairMode;
    private ImageReader[] pairReaders;
    private final int[] pairFrames = new int[2];
    private final long[] pairTimestamps = new long[2];
    private final java.util.Map<Long, byte[]> pairMain = new java.util.LinkedHashMap<>();
    private final java.util.Map<Long, byte[]> pairAux = new java.util.LinkedHashMap<>();
    private boolean pairSaved, physicalStillMode, physicalStillRequested, physicalStillComplete;
    private long physicalStillTimestamp = -1;
    private int pairWidth, pairHeight;
    private java.util.List<String> pairIds;
    private boolean torchMode, torchSeen;
    private CameraManager torchManager;
    private CameraManager.TorchCallback torchCallback;
    private boolean reportedTimestamp;
    private MediaRecorder recorder;
    private Size requestedJpegSize, requestedVideoSize;
    private int frameTarget;

    private void record(String message) {
        Log.i("A12CameraProbe", message);
        try (FileOutputStream out = new FileOutputStream(report, true)) {
            out.write((message + "\n").getBytes("UTF-8"));
        } catch (Exception e) { Log.e("A12CameraProbe", "Report write failed", e); }
        runOnUiThread(() -> text.append(message + "\n"));
    }
    private String metadataValue(Object value) {
        if (value instanceof int[]) return Arrays.toString((int[]) value);
        if (value instanceof byte[]) return Arrays.toString((byte[]) value);
        if (value instanceof float[]) return Arrays.toString((float[]) value);
        if (value instanceof long[]) return Arrays.toString((long[]) value);
        if (value instanceof double[]) return Arrays.toString((double[]) value);
        if (value instanceof Object[]) return Arrays.toString((Object[]) value);
        return String.valueOf(value);
    }
    private Size choose(Size[] sizes, int width, int height) {
        if (sizes == null || sizes.length == 0) throw new IllegalStateException("No stream sizes");
        for (Size s : sizes) if (s.getWidth() == width && s.getHeight() == height) return s;
        Size best = sizes[0];
        for (Size s : sizes) if ((long)s.getWidth()*s.getHeight() < (long)best.getWidth()*best.getHeight()) best = s;
        return best;
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        text = new TextView(this); text.setTextSize(16); setContentView(text);
        id = getIntent().getStringExtra("camera"); if (id == null) id = "0";
        frameTarget = Math.max(35, getIntent().getIntExtra("frameTarget", 100));
        sceneMode = getIntent().getIntExtra("sceneMode", -1);
        focusTest = getIntent().getBooleanExtra("focusTest", false);
        videoMode = getIntent().getBooleanExtra("video", false);
        physicalPairMode = getIntent().getBooleanExtra("physicalPair", false);
        physicalStillMode = physicalPairMode && getIntent().getBooleanExtra("physicalStill", false);
        torchMode = getIntent().getBooleanExtra("torch", false);
        report = new File(getFilesDir(), (physicalPairMode ? "physical-pair-" : torchMode ? "torch-" : videoMode ? "video-" : "camera-") + id + ".txt"); report.delete();
        HandlerThread thread = new HandlerThread("CameraProbe"); thread.start();
        handler = new Handler(thread.getLooper());
        record("CLOCK elapsedNs=" + android.os.SystemClock.elapsedRealtimeNanos() + " monoNs=" + System.nanoTime());
        handler.post(() -> open());
        handler.postDelayed(() -> finishTest("TIMEOUT"), 20000);
    }
    private void open() {
        try {
            CameraManager manager = getSystemService(CameraManager.class);
            record("IDS " + Arrays.toString(manager.getCameraIdList()));
            if (getIntent().getBooleanExtra("inventory", false)) {
                for (String cameraId : manager.getCameraIdList()) {
                    CameraCharacteristics info = manager.getCameraCharacteristics(cameraId);
                    StreamConfigurationMap streams = info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                    record("CAMERA " + cameraId + " facing=" + info.get(CameraCharacteristics.LENS_FACING)
                        + " sensor=" + info.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
                        + " focalLengths=" + Arrays.toString(info.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS))
                        + " capabilities=" + Arrays.toString(info.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES))
                        + " physicalIds=" + info.getPhysicalCameraIds());
                    for (CameraCharacteristics.Key<?> key : info.getKeys()) {
                        String name = key.getName();
                        if (name.startsWith("android.") && !name.startsWith("android.scaler.")
                                && !name.startsWith("android.request.available")
                                && !name.startsWith("android.statistics.info.available")) {
                            record("STANDARD " + cameraId + " " + name + "=" + metadataValue(info.get(key)));
                        }
                    }
                    java.util.ArrayList<String> requestKeys = new java.util.ArrayList<>();
                    for (CaptureRequest.Key<?> key : info.getAvailableCaptureRequestKeys()) requestKeys.add(key.getName());
                    record("REQUEST_KEYS " + cameraId + " " + requestKeys);
                    java.util.ArrayList<String> resultKeys = new java.util.ArrayList<>();
                    for (CaptureResult.Key<?> key : info.getAvailableCaptureResultKeys()) resultKeys.add(key.getName());
                    record("RESULT_KEYS " + cameraId + " " + resultKeys);
                    try {
                        byte[] calibration = info.get(new CameraCharacteristics.Key<byte[]>(
                            "samsung.android.logicalMultiCamera.dualCalibration", byte[].class));
                        record("SAMSUNG_DUAL_CALIBRATION " + cameraId + " bytes="
                            + (calibration == null ? 0 : calibration.length));
                        if (calibration != null && calibration.length > 0) {
                            try (FileOutputStream out = new FileOutputStream(new File(getFilesDir(), "dual-calibration-" + cameraId + ".bin"))) {
                                out.write(calibration);
                            }
                        }
                    } catch (IllegalArgumentException e) {
                        record("SAMSUNG_DUAL_CALIBRATION " + cameraId + " unavailable=" + e.getMessage());
                    }
                    for (int quality : new int[] {CamcorderProfile.QUALITY_HIGH,
                            CamcorderProfile.QUALITY_720P, CamcorderProfile.QUALITY_1080P}) {
                        boolean present = CamcorderProfile.hasProfile(Integer.parseInt(cameraId), quality);
                        if (present) {
                            CamcorderProfile profile = CamcorderProfile.get(Integer.parseInt(cameraId), quality);
                            record("ENCODER_PROFILE " + cameraId + " quality=" + quality + " "
                                + profile.videoFrameWidth + "x" + profile.videoFrameHeight
                                + " fps=" + profile.videoFrameRate + " bitrate=" + profile.videoBitRate);
                        } else record("ENCODER_PROFILE " + cameraId + " quality=" + quality + " absent");
                    }
                    record("FPS " + cameraId + " " + Arrays.toString(info.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)));
                    if (streams == null) { record("NO_STREAM_MAP " + cameraId); continue; }
                    record("JPEG " + cameraId + " " + Arrays.toString(streams.getOutputSizes(ImageFormat.JPEG)));
                    record("JPEG_HIGH_RES " + cameraId + " " + Arrays.toString(streams.getHighResolutionOutputSizes(ImageFormat.JPEG)));
                    record("YUV " + cameraId + " " + Arrays.toString(streams.getOutputSizes(ImageFormat.YUV_420_888)));
                    record("YUV_HIGH_RES " + cameraId + " " + Arrays.toString(streams.getHighResolutionOutputSizes(ImageFormat.YUV_420_888)));
                    record("VIDEO " + cameraId + " " + Arrays.toString(streams.getOutputSizes(MediaRecorder.class)));
                    java.util.ArrayList<Size> encodable = new java.util.ArrayList<>();
                    Size[] videoSizes = streams.getOutputSizes(MediaRecorder.class);
                    if (videoSizes != null) for (Size videoSize : videoSizes) {
                        for (MediaCodecInfo codec : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                            if (!codec.isEncoder() || !codec.isHardwareAccelerated()) continue;
                            try {
                                MediaCodecInfo.VideoCapabilities caps = codec.getCapabilitiesForType("video/avc").getVideoCapabilities();
                                if (caps.areSizeAndRateSupported(videoSize.getWidth(), videoSize.getHeight(), 30)) {
                                    encodable.add(videoSize); break;
                                }
                            } catch (IllegalArgumentException ignored) { }
                        }
                    }
                    record("CODEC_ADVERTISED_VIDEO_30FPS " + cameraId + " " + encodable);
                    record("DEPTH16 " + cameraId + " " + Arrays.toString(streams.getOutputSizes(ImageFormat.DEPTH16)));
                    record("RAW " + cameraId + " " + Arrays.toString(streams.getOutputSizes(ImageFormat.RAW_SENSOR)));
                    for (CameraCharacteristics.Key<?> key : info.getKeys()) {
                        String name = key.getName();
                        if (name.startsWith("samsung.") || name.startsWith("com.samsung") || name.toLowerCase().contains("remosaic")) {
                            Object value = info.get(key);
                            record("VENDOR " + cameraId + " " + name + "=" + metadataValue(value));
                        }
                    }
                }
                finishTest("PASS_INVENTORY");
                return;
            }
            CameraCharacteristics c = manager.getCameraCharacteristics(id);
            record("OPEN " + id + " facing=" + c.get(CameraCharacteristics.LENS_FACING)
                + " level=" + c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL));
            if (sceneMode >= 0) {
                int[] modes = c.get(CameraCharacteristics.CONTROL_AVAILABLE_SCENE_MODES);
                boolean supported = false;
                if (modes != null) for (int mode : modes) if (mode == sceneMode) supported = true;
                record("SCENE_REQUESTED " + sceneMode + " supported=" + supported);
                if (!supported) { finishTest("UNSUPPORTED_SCENE_MODE"); return; }
            }
            if (focusTest) {
                boolean supported = false;
                int[] modes = c.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
                if (modes != null) for (int mode : modes) if (mode == CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE) supported = true;
                if (!supported) { finishTest("UNSUPPORTED_FOCUS_TEST"); return; }
            }
            if (physicalPairMode) { openPhysicalPair(manager, c); return; }
            if (torchMode) { runTorch(manager); return; }
            StreamConfigurationMap map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            if (videoMode) { openVideo(manager, map); return; }
            record("SENSOR pixelArray=" + c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
                + " activeArray=" + c.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE));
            record("JPEG_SIZES " + Arrays.toString(map.getOutputSizes(ImageFormat.JPEG)));
            record("JPEG_HIGH_RES " + Arrays.toString(map.getHighResolutionOutputSizes(ImageFormat.JPEG)));
            StreamConfigurationMap maximum = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION);
            record("JPEG_MAXIMUM_RES " + (maximum == null ? "not advertised" : Arrays.toString(maximum.getOutputSizes(ImageFormat.JPEG))));
            Size ps = choose(map.getOutputSizes(ImageFormat.YUV_420_888), getIntent().getIntExtra("physicalWidth", 640), getIntent().getIntExtra("physicalHeight", 480));
            Size[] jpegSizes = map.getOutputSizes(ImageFormat.JPEG);
            Size[] highRes = map.getHighResolutionOutputSizes(ImageFormat.JPEG);
            if (highRes != null && highRes.length > 0) {
                Size[] combined = Arrays.copyOf(jpegSizes, jpegSizes.length + highRes.length);
                System.arraycopy(highRes, 0, combined, jpegSizes.length, highRes.length);
                jpegSizes = combined;
            }
            Size js = choose(jpegSizes,
                getIntent().getIntExtra("jpegWidth", 1920), getIntent().getIntExtra("jpegHeight", 1080));
            int requestedWidth = getIntent().getIntExtra("jpegWidth", 1920);
            int requestedHeight = getIntent().getIntExtra("jpegHeight", 1080);
            if (getIntent().getBooleanExtra("samsungPrivateSize", false)) {
                int[] privateConfigs = c.get(new CameraCharacteristics.Key<int[]>(
                    "samsung.android.scaler.availablePictureStreamConfigurations", int[].class));
                record("SAMSUNG_PRIVATE_CONFIGS " + Arrays.toString(privateConfigs));
                boolean found = false;
                if (privateConfigs != null) for (int i = 0; i + 3 < privateConfigs.length; i += 4) {
                    if (privateConfigs[i] == 0x21 /* HAL_PIXEL_FORMAT_BLOB */ && privateConfigs[i+1] == requestedWidth
                        && privateConfigs[i+2] == requestedHeight && privateConfigs[i+3] == 0) found = true;
                }
                record("SAMSUNG_PRIVATE_SIZE " + requestedWidth + "x" + requestedHeight + " advertised=" + found);
                if (!found) { finishTest("UNSUPPORTED_PRIVATE_RESOLUTION"); return; }
                js = new Size(requestedWidth, requestedHeight);
            }
            record("JPEG_REQUESTED " + requestedWidth + "x" + requestedHeight
                + " supported=" + (js.getWidth() == requestedWidth && js.getHeight() == requestedHeight));
            if (getIntent().getBooleanExtra("requireRequestedSize", false)
                    && (js.getWidth() != requestedWidth || js.getHeight() != requestedHeight)) {
                finishTest("UNSUPPORTED_RESOLUTION");
                return;
            }
            record("STREAMS YUV=" + ps + " JPEG=" + js);
            preview = ImageReader.newInstance(ps.getWidth(), ps.getHeight(), ImageFormat.YUV_420_888, 3);
            requestedJpegSize = js;
            jpeg = ImageReader.newInstance(js.getWidth(), js.getHeight(), ImageFormat.JPEG, 2);
            preview.setOnImageAvailableListener(reader -> {
                try (Image image = reader.acquireLatestImage()) {
                    if (image == null) return;
                    int count = frames.incrementAndGet();
                    if (count == 1 || count == 30 || count == frameTarget) record("YUV frame=" + count + " timestamp=" + image.getTimestamp());
                    if (count == 30) { if (focusTest) triggerFocus(); else capture(); }
                    if (count >= frameTarget && captured && captureResultSeen) finishTest(photoOutcome());
                } catch (Exception e) { record("YUV_ERROR " + e); finishTest("FAIL"); }
            }, handler);
            jpeg.setOnImageAvailableListener(reader -> {
                try (Image image = reader.acquireNextImage()) {
                    if (image == null) return;
                    ByteBuffer buffer = image.getPlanes()[0].getBuffer();
                    byte[] bytes = new byte[buffer.remaining()]; buffer.get(bytes);
                    File file = new File(getFilesDir(), "camera-" + id + ".jpg");
                    try (FileOutputStream out = new FileOutputStream(file)) { out.write(bytes); }
                    BitmapFactory.Options bounds = new BitmapFactory.Options();
                    bounds.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
                    record("JPEG_DIMENSIONS " + bounds.outWidth + "x" + bounds.outHeight + " expected=" + requestedJpegSize);
                    if (bounds.outWidth != requestedJpegSize.getWidth() || bounds.outHeight != requestedJpegSize.getHeight()) {
                        throw new IllegalStateException("JPEG dimensions differ from requested stream");
                    }
                    BitmapFactory.Options options = new BitmapFactory.Options();
                    options.inSampleSize = 8;
                    Bitmap decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
                    if (decoded == null) throw new IllegalStateException("JPEG decode failed");
                    record("JPEG bytes=" + bytes.length + " decoded=" + decoded.getWidth() + "x" + decoded.getHeight()
                        + " timestamp=" + image.getTimestamp());
                    decoded.recycle();
                    captured = true;
                    if (frames.get() >= frameTarget && captureResultSeen) finishTest(photoOutcome());
                } catch (Exception e) { record("JPEG_ERROR " + e); finishTest("FAIL"); }
            }, handler);
            manager.openCamera(id, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice device) { camera = device; configure(); }
                @Override public void onDisconnected(CameraDevice device) { record("DISCONNECTED"); device.close(); finishTest("FAIL"); }
                @Override public void onError(CameraDevice device, int error) { record("DEVICE_ERROR " + error); device.close(); finishTest("FAIL"); }
            }, handler);
        } catch (Exception e) { record("OPEN_ERROR " + e); finishTest("FAIL"); }
    }
    private byte[] copyNv21(Image image) {
        int width = image.getWidth(), height = image.getHeight(), count = width * height;
        byte[] result = new byte[count + count / 2];
        Image.Plane[] planes = image.getPlanes();
        ByteBuffer yPlane = planes[0].getBuffer().duplicate();
        if (planes[0].getPixelStride() != 1) throw new IllegalStateException("Unsupported Y plane pixel stride");
        for (int row = 0; row < height; row++) {
            yPlane.position(row * planes[0].getRowStride());
            yPlane.get(result, row * width, width);
        }
        ByteBuffer uPlane = planes[1].getBuffer().duplicate(), vPlane = planes[2].getBuffer().duplicate();
        int uStride = planes[1].getPixelStride(), vStride = planes[2].getPixelStride();
        int uSpan = (width / 2 - 1) * uStride + 1, vSpan = (width / 2 - 1) * vStride + 1;
        byte[] uRow = new byte[uSpan], vRow = new byte[vSpan];
        for (int row = 0; row < height / 2; row++) {
            uPlane.position(row * planes[1].getRowStride()); uPlane.get(uRow);
            vPlane.position(row * planes[2].getRowStride()); vPlane.get(vRow);
            for (int column = 0; column < width / 2; column++) {
                int index = count + row * width + column * 2;
                result[index] = vRow[column * vStride];
                result[index + 1] = uRow[column * uStride];
            }
        }
        return result;
    }
    private void trySaveMatchedPair(long timestamp) throws Exception {
        if (pairSaved || timestamp < 0 || !pairMain.containsKey(timestamp) || !pairAux.containsKey(timestamp)) return;
        for (int index = 0; index < 2; index++) {
            byte[] pixels = (index == 0 ? pairMain : pairAux).get(timestamp);
            try (FileOutputStream out = new FileOutputStream(new File(getFilesDir(), "physical-" + pairIds.get(index) + "-synced.nv21"))) {
                out.write(pixels);
            }
        }
        pairSaved = true;
        pairMain.clear(); pairAux.clear();
        record("PHYSICAL_SAVED_PAIR timestamp=" + timestamp + " size=" + pairWidth + "x" + pairHeight
            + " still=" + physicalStillMode);
    }
    private void saveMatchedPair(Image image, int streamIndex, java.util.List<String> physical) throws Exception {
        if (pairSaved || (physicalStillMode && !physicalStillRequested)) return;
        java.util.Map<Long, byte[]> own = streamIndex == 0 ? pairMain : pairAux;
        long timestamp = image.getTimestamp();
        own.put(timestamp, copyNv21(image));
        while (own.size() > 3) own.remove(own.keySet().iterator().next());
        trySaveMatchedPair(physicalStillMode ? physicalStillTimestamp : timestamp);
    }
    private void capturePhysicalStill() {
        if (physicalStillRequested || done) return;
        physicalStillRequested = true;
        record("PHYSICAL_STILL_REQUESTED");
        try {
            CaptureRequest.Builder request = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
            applyScene(request);
            for (ImageReader reader : pairReaders) request.addTarget(reader.getSurface());
            session.capture(request.build(), new CameraCaptureSession.CaptureCallback() {
                @Override public void onCaptureStarted(CameraCaptureSession s, CaptureRequest r, long timestamp, long frameNumber) {
                    physicalStillTimestamp = timestamp;
                    record("PHYSICAL_STILL_STARTED timestamp=" + timestamp + " frame=" + frameNumber);
                }
                @Override public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest r, TotalCaptureResult result) {
                    Long timestamp = result.get(CaptureResult.SENSOR_TIMESTAMP);
                    if (timestamp != null) physicalStillTimestamp = timestamp;
                    recordControls("PAIR_STILL_CONTROLS", result);
                    for (java.util.Map.Entry<String, CaptureResult> entry : result.getPhysicalCameraResults().entrySet()) {
                        record("PHYSICAL_STILL_METADATA " + entry.getKey()
                            + " timestamp=" + entry.getValue().get(CaptureResult.SENSOR_TIMESTAMP)
                            + " iso=" + entry.getValue().get(CaptureResult.SENSOR_SENSITIVITY)
                            + " exposureNs=" + entry.getValue().get(CaptureResult.SENSOR_EXPOSURE_TIME));
                    }
                    physicalStillComplete = true;
                    try { trySaveMatchedPair(physicalStillTimestamp); }
                    catch (Exception e) { record("PHYSICAL_STILL_SAVE_ERROR " + e); finishTest("FAIL"); }
                    if (pairSaved && pairFrames[0] >= frameTarget && pairFrames[1] >= frameTarget) finishTest("PASS_PAIR_STILL");
                }
                @Override public void onCaptureFailed(CameraCaptureSession s, CaptureRequest r, CaptureFailure failure) {
                    record("PHYSICAL_STILL_FAILED " + failure.getReason()); finishTest("FAIL");
                }
            }, handler);
        } catch (Exception e) { record("PHYSICAL_STILL_ERROR " + e); finishTest("FAIL"); }
    }
    private int colorByte(int value) { return Math.max(0, Math.min(255, value)); }
    private void saveYuvPreview(Image image, String physicalId) throws Exception {
        int width = image.getWidth(), height = image.getHeight();
        Image.Plane[] planes = image.getPlanes();
        ByteBuffer yPlane = planes[0].getBuffer(), uPlane = planes[1].getBuffer(), vPlane = planes[2].getBuffer();
        int[] pixels = new int[width * height];
        long sumY = 0, sumU = 0, sumV = 0;
        for (int row = 0; row < height; row++) for (int column = 0; column < width; column++) {
            int y = yPlane.get(row * planes[0].getRowStride() + column * planes[0].getPixelStride()) & 255;
            int u = uPlane.get((row / 2) * planes[1].getRowStride() + (column / 2) * planes[1].getPixelStride()) & 255;
            int v = vPlane.get((row / 2) * planes[2].getRowStride() + (column / 2) * planes[2].getPixelStride()) & 255;
            sumY += y; sumU += u; sumV += v;
            int c = Math.max(0, y - 16), d = u - 128, e = v - 128;
            int r = colorByte((298 * c + 409 * e + 128) >> 8);
            int g = colorByte((298 * c - 100 * d - 208 * e + 128) >> 8);
            int b = colorByte((298 * c + 516 * d + 128) >> 8);
            pixels[row * width + column] = 0xff000000 | (r << 16) | (g << 8) | b;
        }
        Bitmap bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
        try (FileOutputStream out = new FileOutputStream(new File(getFilesDir(), "physical-" + physicalId + ".png"))) {
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new IllegalStateException("PNG encode failed");
        } finally { bitmap.recycle(); }
        int count = width * height;
        record("PHYSICAL_PIXELS " + physicalId + " yMean=" + (sumY / count)
            + " uMean=" + (sumU / count) + " vMean=" + (sumV / count));
    }
    private void openPhysicalPair(CameraManager manager, CameraCharacteristics info) throws Exception {
        java.util.ArrayList<String> physical = new java.util.ArrayList<>(info.getPhysicalCameraIds());
        java.util.Collections.sort(physical);
        record("PHYSICAL_IDS " + physical);
        if (physical.size() != 2) { finishTest("UNSUPPORTED_PHYSICAL_PAIR"); return; }
        for (String physicalId : physical) new File(getFilesDir(), "physical-" + physicalId + "-synced.nv21").delete();
        pairIds = physical;
        pairReaders = new ImageReader[2];
        java.util.ArrayList<OutputConfiguration> outputs = new java.util.ArrayList<>();
        for (int index = 0; index < 2; index++) {
            final int streamIndex = index;
            final String physicalId = physical.get(index);
            CameraCharacteristics physicalInfo = manager.getCameraCharacteristics(physicalId);
            StreamConfigurationMap physicalStreams = physicalInfo.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            java.util.ArrayList<Size> sizes = new java.util.ArrayList<>(Arrays.asList(physicalStreams.getOutputSizes(ImageFormat.YUV_420_888)));
            Size[] highResolution = physicalStreams.getHighResolutionOutputSizes(ImageFormat.YUV_420_888);
            if (highResolution != null) sizes.addAll(Arrays.asList(highResolution));
            int width = getIntent().getIntExtra("physicalWidth", 640), height = getIntent().getIntExtra("physicalHeight", 480);
            Size size = choose(sizes.toArray(new Size[0]), width, height);
            if (size.getWidth() != width || size.getHeight() != height) {
                record("PHYSICAL_UNSUPPORTED_SIZE " + physicalId + " requested=" + width + "x" + height);
                finishTest("UNSUPPORTED_PHYSICAL_SIZE"); return;
            }
            pairWidth = size.getWidth(); pairHeight = size.getHeight();
            pairReaders[index] = ImageReader.newInstance(size.getWidth(), size.getHeight(), ImageFormat.YUV_420_888, 3);
            OutputConfiguration output = new OutputConfiguration(pairReaders[index].getSurface());
            output.setPhysicalCameraId(physicalId);
            outputs.add(output);
            record("PHYSICAL_STREAM " + physicalId + " " + size);
            pairReaders[index].setOnImageAvailableListener(reader -> {
                try (Image image = reader.acquireNextImage()) {
                    if (image == null) return;
                    saveMatchedPair(image, streamIndex, physical);
                    pairFrames[streamIndex]++;
                    pairTimestamps[streamIndex] = image.getTimestamp();
                    if (pairFrames[streamIndex] == 30 && getIntent().getBooleanExtra("physicalSavePreviews", true)) saveYuvPreview(image, physicalId);
                    if (pairFrames[streamIndex] == 1 || pairFrames[streamIndex] == 30)
                        record("PHYSICAL_FRAME " + physicalId + " count=" + pairFrames[streamIndex]
                            + " timestamp=" + image.getTimestamp());
                    if (physicalStillMode && pairFrames[0] >= 30 && pairFrames[1] >= 30) capturePhysicalStill();
                    if (pairSaved && (!physicalStillMode || physicalStillComplete)
                            && pairFrames[0] >= frameTarget && pairFrames[1] >= frameTarget) {
                        record("PHYSICAL_TIMESTAMPS " + Arrays.toString(pairTimestamps));
                        finishTest(physicalStillMode ? "PASS_PAIR_STILL" : "PASS_PAIR");
                    }
                } catch (Exception e) { record("PHYSICAL_IMAGE_ERROR " + e); finishTest("FAIL"); }
            }, handler);
        }
        manager.openCamera(id, new CameraDevice.StateCallback() {
            @Override public void onOpened(CameraDevice device) {
                camera = device;
                try {
                    camera.createCaptureSessionByOutputConfigurations(outputs, new CameraCaptureSession.StateCallback() {
                        @Override public void onConfigured(CameraCaptureSession configured) {
                            session = configured;
                            try {
                                CaptureRequest.Builder request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                                applyScene(request);
                                for (ImageReader reader : pairReaders) request.addTarget(reader.getSurface());
                                session.setRepeatingRequest(request.build(), new CameraCaptureSession.CaptureCallback() {
                                    @Override public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest r, TotalCaptureResult result) {
                                        if (!reportedTimestamp) {
                                            reportedTimestamp = true;
                                            recordControls("PAIR_CONTROLS", result);
                                        }
                                    }
                                }, handler);
                                record("PHYSICAL_REPEATING");
                            } catch (Exception e) { record("PHYSICAL_REPEAT_ERROR " + e); finishTest("FAIL"); }
                        }
                        @Override public void onConfigureFailed(CameraCaptureSession failed) {
                            record("PHYSICAL_CONFIGURE_FAILED"); finishTest("FAIL");
                        }
                    }, handler);
                } catch (Exception e) { record("PHYSICAL_CONFIGURE_ERROR " + e); finishTest("FAIL"); }
            }
            @Override public void onDisconnected(CameraDevice device) { device.close(); record("DISCONNECTED"); finishTest("FAIL"); }
            @Override public void onError(CameraDevice device, int error) { device.close(); record("DEVICE_ERROR " + error); finishTest("FAIL"); }
        }, handler);
    }
    private String photoOutcome() { return focusTest && !focusValid ? "FAIL_FOCUS" : "PASS"; }
    private void observeFocus(TotalCaptureResult result) {
        if (!focusTest || !focusRequested || photoRequested) return;
        Integer state = result.get(CaptureResult.CONTROL_AF_STATE);
        if (state != null && !state.equals(lastFocusState)) {
            lastFocusState = state;
            record("FOCUS_STATE " + state + " distance=" + result.get(CaptureResult.LENS_FOCUS_DISTANCE));
        }
        if (Integer.valueOf(CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED).equals(state)
                || Integer.valueOf(CaptureResult.CONTROL_AF_STATE_NOT_FOCUSED_LOCKED).equals(state)) {
            focusValid = Integer.valueOf(CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED).equals(state);
            capture();
        }
    }
    private void triggerFocus() {
        if (focusRequested || done) return;
        focusRequested = true;
        record("FOCUS_TRIGGER_START");
        try {
            CaptureRequest.Builder request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            request.addTarget(preview.getSurface());
            applyScene(request);
            request.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_START);
            session.capture(request.build(), new CameraCaptureSession.CaptureCallback() {
                @Override public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest r, TotalCaptureResult result) { observeFocus(result); }
                @Override public void onCaptureFailed(CameraCaptureSession s, CaptureRequest r, CaptureFailure failure) {
                    record("FOCUS_TRIGGER_FAILED " + failure.getReason()); capture();
                }
            }, handler);
            handler.postDelayed(() -> {
                if (!done && !photoRequested) { record("FOCUS_TIMEOUT"); capture(); }
            }, 5000);
        } catch (Exception e) { record("FOCUS_ERROR " + e); finishTest("FAIL"); }
    }
    private void applyScene(CaptureRequest.Builder request) {
        request.set(CaptureRequest.CONTROL_MODE, sceneMode >= 0
            ? CaptureRequest.CONTROL_MODE_USE_SCENE_MODE : CaptureRequest.CONTROL_MODE_AUTO);
        if (sceneMode >= 0) request.set(CaptureRequest.CONTROL_SCENE_MODE, sceneMode);
        if (focusTest) request.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
        if (getIntent().hasExtra("samsungShootingMode")) {
            int mode = getIntent().getIntExtra("samsungShootingMode", 1);
            request.set(new CaptureRequest.Key<Integer>("samsung.android.control.shootingMode", Integer.class), mode);
            record("SAMSUNG_REQUEST shootingMode=" + mode);
        }
        if (getIntent().hasExtra("samsungBlurStrength")) {
            int strength = getIntent().getIntExtra("samsungBlurStrength", 0);
            request.set(new CaptureRequest.Key<Integer>("samsung.android.control.bokehBlurStrength", Integer.class), strength);
            record("SAMSUNG_REQUEST bokehBlurStrength=" + strength);
        }

    }
    private void recordControls(String phase, TotalCaptureResult result) {
        record(phase + " controlMode=" + result.get(CaptureResult.CONTROL_MODE)
            + " sceneMode=" + result.get(CaptureResult.CONTROL_SCENE_MODE)
            + " aeState=" + result.get(CaptureResult.CONTROL_AE_STATE)
            + " afState=" + result.get(CaptureResult.CONTROL_AF_STATE)
            + " awbState=" + result.get(CaptureResult.CONTROL_AWB_STATE)
            + " exposureNs=" + result.get(CaptureResult.SENSOR_EXPOSURE_TIME)
            + " iso=" + result.get(CaptureResult.SENSOR_SENSITIVITY)
            + " focusDiopters=" + result.get(CaptureResult.LENS_FOCUS_DISTANCE)
            + " gains=" + result.get(CaptureResult.COLOR_CORRECTION_GAINS)
            + " noiseReduction=" + result.get(CaptureResult.NOISE_REDUCTION_MODE)
            + " edge=" + result.get(CaptureResult.EDGE_MODE)
            + " jpegQuality=" + result.get(CaptureResult.JPEG_QUALITY)
            + " flashState=" + result.get(CaptureResult.FLASH_STATE)
            + " physicalIds=" + result.getPhysicalCameraResults().keySet());
        for (String name : new String[] {"samsung.android.control.dynamicShotHint",
                "samsung.android.sensor.streamType", "samsung.android.control.bokehState",
                "samsung.android.control.bokehBlurStrength"}) {
            try {
                record(phase + " " + name + "=" + result.get(new CaptureResult.Key<Integer>(name, Integer.class)));
            } catch (IllegalArgumentException e) { record(phase + " " + name + " unavailable=" + e.getMessage()); }
        }
        for (CaptureResult.Key<?> key : result.getKeys()) {
            String name = key.getName();
            if (name.startsWith("com.mediatek.hdrfeature.") || name.startsWith("com.mediatek.mfnrfeature.")
                    || name.startsWith("com.mediatek.nrfeature."))
                record(phase + " " + name + "=" + metadataValue(result.get(key)));
        }
    }
    private void configure() {
        try {
            camera.createCaptureSession(Arrays.asList(preview.getSurface(), jpeg.getSurface()), new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession configured) {
                    session = configured;
                    try {
                        CaptureRequest.Builder request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                        request.addTarget(preview.getSurface());
                        applyScene(request);
                        session.setRepeatingRequest(request.build(), new CameraCaptureSession.CaptureCallback() {
                                    @Override public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest r, TotalCaptureResult result) {
                                        observeFocus(result);
                                        if (!reportedTimestamp) {
                                            reportedTimestamp = true;
                                            recordControls("PREVIEW_CONTROLS", result);
                                            record("SENSOR timestamp=" + result.get(CaptureResult.SENSOR_TIMESTAMP)
                                                + " elapsedNs=" + android.os.SystemClock.elapsedRealtimeNanos());
                                        }
                                    }
                                }, handler);
                        record("REPEATING");
                    } catch (Exception e) { record("REPEAT_ERROR " + e); finishTest("FAIL"); }
                }
                @Override public void onConfigureFailed(CameraCaptureSession failed) { record("CONFIGURE_FAILED"); finishTest("FAIL"); }
            }, handler);
        } catch (Exception e) { record("CONFIGURE_ERROR " + e); finishTest("FAIL"); }
    }
    private void capture() {
        if (photoRequested || done) return;
        photoRequested = true;
        try {
            CaptureRequest.Builder request = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
            request.addTarget(jpeg.getSurface());
            applyScene(request);
            if (getIntent().getBooleanExtra("remosaic", false)) {
                request.set(new CaptureRequest.Key<Integer>("com.mediatek.control.capture.remosaicenable", Integer.class), 1);
                record("REMOSAIC_REQUESTED 1");
            }
            session.capture(request.build(), new CameraCaptureSession.CaptureCallback() {
                @Override public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest r, TotalCaptureResult result) {
                    recordControls("STILL_CONTROLS", result);
                    if (sceneMode >= 0 && !Integer.valueOf(sceneMode).equals(result.get(CaptureResult.CONTROL_SCENE_MODE))) {
                        finishTest("SCENE_MODE_NOT_APPLIED"); return;
                    }
                    captureResultSeen = true;
                    if (captured && frames.get() >= frameTarget) finishTest(photoOutcome());
                }
                @Override public void onCaptureFailed(CameraCaptureSession s, CaptureRequest r, CaptureFailure f) {
                    record("CAPTURE_FAILED " + f.getReason()); finishTest("FAIL");
                }
            }, handler);
            record("CAPTURE_REQUESTED");
        } catch (Exception e) { record("CAPTURE_ERROR " + e); finishTest("FAIL"); }
    }
    private void openVideo(CameraManager manager, StreamConfigurationMap map) throws Exception {
        Size size = choose(map.getOutputSizes(MediaRecorder.class),
            getIntent().getIntExtra("videoWidth", 1280), getIntent().getIntExtra("videoHeight", 720));
        requestedVideoSize = size;
        if (getIntent().getBooleanExtra("requireRequestedSize", false)
                && (size.getWidth() != getIntent().getIntExtra("videoWidth", 1280)
                    || size.getHeight() != getIntent().getIntExtra("videoHeight", 720))) {
            finishTest("UNSUPPORTED_RESOLUTION"); return;
        }
        File file = new File(getFilesDir(), "video-" + id + ".mp4");
        recorder = new MediaRecorder();
        recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE);
        recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
        recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
        recorder.setVideoSize(size.getWidth(), size.getHeight());
        recorder.setVideoFrameRate(30);
        recorder.setVideoEncodingBitRate(4000000);
        recorder.setOutputFile(file.getAbsolutePath());
        recorder.prepare();
        record("VIDEO_STREAM " + size + " fps=30");
        manager.openCamera(id, new CameraDevice.StateCallback() {
            @Override public void onOpened(CameraDevice device) {
                camera = device;
                try {
                    camera.createCaptureSession(Arrays.asList(recorder.getSurface()), new CameraCaptureSession.StateCallback() {
                        @Override public void onConfigured(CameraCaptureSession configured) {
                            session = configured;
                            try {
                                CaptureRequest.Builder request = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
                                request.addTarget(recorder.getSurface());
                                applyScene(request);
                                session.setRepeatingRequest(request.build(), new CameraCaptureSession.CaptureCallback() {
                                    @Override public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest r, TotalCaptureResult result) {
                                        if (!reportedTimestamp) {
                                            reportedTimestamp = true;
                                            recordControls("PREVIEW_CONTROLS", result);
                                            record("SENSOR timestamp=" + result.get(CaptureResult.SENSOR_TIMESTAMP)
                                                + " elapsedNs=" + android.os.SystemClock.elapsedRealtimeNanos());
                                        }
                                    }
                                }, handler);
                                recorder.start();
                                record("RECORDING");
                                handler.postDelayed(() -> completeVideo(file), 6000);
                            } catch (Exception e) { record("RECORD_ERROR " + e); finishTest("FAIL"); }
                        }
                        @Override public void onConfigureFailed(CameraCaptureSession failed) { record("VIDEO_CONFIGURE_FAILED"); finishTest("FAIL"); }
                    }, handler);
                } catch (Exception e) { record("VIDEO_CONFIGURE_ERROR " + e); finishTest("FAIL"); }
            }
            @Override public void onDisconnected(CameraDevice device) { device.close(); record("DISCONNECTED"); finishTest("FAIL"); }
            @Override public void onError(CameraDevice device, int error) { device.close(); record("DEVICE_ERROR " + error); finishTest("FAIL"); }
        }, handler);
    }
    private void completeVideo(File file) {
        if (done) return;
        try {
            recorder.stop();
            session.stopRepeating();
            try (MediaMetadataRetriever retriever = new MediaMetadataRetriever()) {
                retriever.setDataSource(file.getAbsolutePath());
                long duration = Long.parseLong(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                Bitmap frame = retriever.getFrameAtTime(1000000);
                if (duration < 3000 || frame == null) throw new IllegalStateException("Missing video frames/duration");
                if (frame.getWidth() != requestedVideoSize.getWidth() || frame.getHeight() != requestedVideoSize.getHeight())
                    throw new IllegalStateException("Video dimensions differ from requested stream");
                record("VIDEO bytes=" + file.length() + " durationMs=" + duration + " decoded=" + frame.getWidth() + "x" + frame.getHeight());
                frame.recycle();
            }
            finishTest("PASS");
        } catch (Exception e) { record("VIDEO_ERROR " + e); finishTest("FAIL"); }
    }
    private void runTorch(CameraManager manager) throws Exception {
        torchManager = manager;
        torchCallback = new CameraManager.TorchCallback() {
            @Override public void onTorchModeChanged(String cameraId, boolean enabled) {
                if (!id.equals(cameraId)) return;
                record("TORCH_STATE " + enabled);
                if (enabled) torchSeen = true;
            }
        };
        manager.registerTorchCallback(torchCallback, handler);
        manager.setTorchMode(id, true);
        record("TORCH_REQUEST_ON");
        handler.postDelayed(() -> {
            try {
                manager.setTorchMode(id, false);
                record("TORCH_REQUEST_OFF");
                finishTest(torchSeen ? "PASS" : "FAIL");
            } catch (Exception e) { record("TORCH_ERROR " + e); finishTest("FAIL"); }
        }, 2500);
    }
    private void finishTest(String result) {
        if (done) return; done = true;
        record("RESULT " + result + (physicalPairMode ? " mode=physical-pair counts=" + Arrays.toString(pairFrames) : torchMode ? " mode=torch" : videoMode ? " mode=video" : " frames=" + frames.get() + " jpeg=" + captured));
        if (torchManager != null) {
            try { torchManager.setTorchMode(id, false); } catch (Exception ignored) { }
            if (torchCallback != null) torchManager.unregisterTorchCallback(torchCallback);
        }
        if (session != null) session.close();
        if (camera != null) camera.close();
        if (pairReaders != null) for (ImageReader reader : pairReaders) if (reader != null) reader.close();
        if (preview != null) preview.close();
        if (jpeg != null) jpeg.close();
        if (recorder != null) { recorder.release(); recorder = null; }
        handler.removeCallbacksAndMessages(null);
    }
    @Override public void onDestroy() {
        handler.post(() -> finishTest("STOPPED"));
        super.onDestroy();
    }
}
