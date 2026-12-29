// SPDX-License-Identifier: Apache-2.0
package org.lineageos.aperture.processing;
import android.content.Context;
import android.hardware.camera2.*;
import android.os.CancellationSignal;
import android.graphics.*;
import java.io.ByteArrayOutputStream;

/** A12-specific paired capture. Does not load any Samsung application or SDK. */
public final class DepthPortraitEngine {
    public static final class Result {
        public byte[] jpeg;
        public boolean applied;
        public String detail;
        public int iso;
        public float focalLength, aperture;
        public int flash;
        public long exposureNs;
    }
    public static Result capture(Context context,int flash,double focusX,double focusY,CancellationSignal cancellation) throws Exception {
        System.loadLibrary("opencv_java4");
        CameraManager manager=context.getSystemService(CameraManager.class);
        byte[] calibration=manager.getCameraCharacteristics("23").get(new CameraCharacteristics.Key<byte[]>("samsung.android.logicalMultiCamera.dualCalibration",byte[].class));
        FramePairCapture.Pair pair=FramePairCapture.capture(manager,flash,focusX,focusY,cancellation);
        cancellation.throwIfCanceled();
        Result result=new Result();
        Integer iso=pair.result.get(CaptureResult.SENSOR_SENSITIVITY); Long exposure=pair.result.get(CaptureResult.SENSOR_EXPOSURE_TIME);
        Float focal=pair.result.get(CaptureResult.LENS_FOCAL_LENGTH), aperture=pair.result.get(CaptureResult.LENS_APERTURE);
        Integer flashState=pair.result.get(CaptureResult.FLASH_STATE);
        result.focalLength=focal==null?0:focal;result.aperture=aperture==null?0:aperture;
        result.flash=flashState!=null && flashState==CaptureResult.FLASH_STATE_FIRED?1:0;
        result.iso=iso==null?0:iso; result.exposureNs=exposure==null?0:exposure;
        try {
            StereoPortrait.Result portrait=StereoPortrait.process(pair.main,4000,3000,pair.auxiliary,1600,1200,calibration,focusX,focusY);
            result.jpeg=portrait.jpeg;result.applied=true;
            result.detail="matches="+portrait.matches+" epipolar="+portrait.epipolarMedian+" valid="+portrait.validFraction+" focusValid="+portrait.focusValidFraction+" processMs="+portrait.elapsedMs;
        } catch(IllegalArgumentException | IllegalStateException lowConfidence) {
            ByteArrayOutputStream jpeg=new ByteArrayOutputStream();
            if(!new YuvImage(pair.main,ImageFormat.NV21,4000,3000,null).compressToJpeg(new Rect(0,0,4000,3000),95,jpeg))throw new IllegalStateException("JPEG encode failed");
            result.jpeg=jpeg.toByteArray();result.applied=false;result.detail=lowConfidence.getMessage();
        }
        cancellation.throwIfCanceled();
        android.util.Log.i("ApertureDepth","Paired capture physical="+pair.result.getPhysicalCameraResults().keySet()+" torch="+pair.result.get(CaptureResult.FLASH_STATE)+" iso="+result.iso+" applied="+result.applied+" "+result.detail);
        return result;
    }
}
