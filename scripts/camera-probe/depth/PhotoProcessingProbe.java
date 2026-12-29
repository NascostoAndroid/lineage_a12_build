// SPDX-License-Identifier: Apache-2.0
import java.nio.file.*;
import org.lineageos.aperture.processing.*;
public final class PhotoProcessingProbe {
 public static void main(String[] args) { try {
  System.load(args[0]+"/libc++_shared.so");System.load(args[0]+"/libopencv_java4.so");
  Path input=Paths.get(args[1]);
  if(args[2].equals("negative")) {
   byte[] mono=new byte[1600*1200*3/2];java.util.Arrays.fill(mono,(byte)128);
   try { StereoPortrait.process(Files.readAllBytes(input.resolve("main.nv21")),4000,3000,mono,1600,1200,Files.readAllBytes(input.resolve("calibration.bin")),.5,.5);
     throw new AssertionError("Textureless depth image was accepted");
   } catch(IllegalStateException expected) { System.out.println("NEGATIVE_CONTROL_PASS "+expected.getMessage()); }
  } else {
   long start=System.nanoTime();byte[] filtered=NoiseReductionEngine.reduce(Files.readAllBytes(input.resolve("main.jpg")));
   Files.write(Paths.get(args[3]),filtered);System.out.println("NOISE_PASS bytes="+filtered.length+" elapsedMs="+(System.nanoTime()-start)/1000000);
  }
  System.exit(0);
 }catch(Throwable error){error.printStackTrace(System.out);System.exit(1);} }
}
