Aperture A12: experimental stereo portrait

Own Apache-2.0 Java code. OpenCV Android 4.14.0 is Apache-2.0; bundled third-party notices follow. ITT is used under its BSD-3-Clause option. No non-free algorithms or IPP binaries are included. OpenCV binaries are fetched from Maven with a pinned SHA256 by scripts/prepare-aperture-depth.sh. No Samsung application code, assets or calibration data are distributed here. Existing device-specific HAL/calibration is read through Camera2 on the A125M only. The mono sensor is not an independently selectable lens.

OpenCV: https://github.com/opencv/opencv/tree/4.14.0
Runtime libc++: Apache-2.0 WITH LLVM-exception (license text from LLVM 18.1.8).
This is an experimental depth-based background blur, not a claim of Samsung feature/quality parity.

Noise reduction: own mild bilateral luma/chroma pipeline using OpenCV. Off by default, still photos only. Preserves output dimensions and APP1 metadata; processes up to 16 MP to limit memory. Larger frames retain the original with a notice. Portrait captures 4000x3000 + 1600x1200 and rejects unreliable depth rather than inventing a mask; the option to disable depth stores an ordinary photo. Stock firmware is not copied into this component.
