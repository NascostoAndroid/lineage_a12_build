// SPDX-License-Identifier: Apache-2.0
import java.nio.file.*;
import org.opencv.core.Core;
import org.lineageos.aperture.processing.StereoPortrait;
public final class DepthProcessProbe {
 public static void main(String[] args){try{
  String root=args[0];System.load(root+"/libc++_shared.so");System.load(root+"/libopencv_java4.so");
  Path input=Paths.get(args[1]),output=Paths.get(args[6]);Files.createDirectories(output);
  StereoPortrait.Result result=StereoPortrait.process(Files.readAllBytes(input.resolve("main.nv21")),Integer.parseInt(args[2]),Integer.parseInt(args[3]),
   Files.readAllBytes(input.resolve("depth.nv21")),Integer.parseInt(args[4]),Integer.parseInt(args[5]),Files.readAllBytes(input.resolve("calibration.bin")),.5,.5);
  Files.write(output.resolve("portrait.jpg"),result.jpeg);Files.write(output.resolve("mask.png"),result.maskPng);Files.write(output.resolve("disparity.png"),result.disparityPng);
  String report="DEPTH_PROCESS_PASS OpenCV="+Core.VERSION+" matches="+result.matches+" epipolarMedian="+result.epipolarMedian+" validFraction="+result.validFraction
   +" focusValidFraction="+result.focusValidFraction+" focusDisparity="+result.focusDisparity+" elapsedMs="+result.elapsedMs+" jpegBytes="+result.jpeg.length+"\n";
  Files.write(output.resolve("report.txt"),report.getBytes(java.nio.charset.StandardCharsets.UTF_8));System.out.print(report);System.exit(0);
 }catch(Throwable e){e.printStackTrace(System.out);System.exit(1);}}
}
