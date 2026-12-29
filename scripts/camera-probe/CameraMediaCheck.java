import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.media.MediaDataSource;
import java.io.RandomAccessFile;
import java.io.IOException;

/** Decode only the named files produced by camera regression tests. */
public final class CameraMediaCheck {
    private static final class Source extends MediaDataSource {
        private final RandomAccessFile file;
        Source(String path) throws IOException { file = new RandomAccessFile(path,"r"); }
        @Override public synchronized int readAt(long position, byte[] buffer, int offset, int size) throws IOException {
            if (position >= file.length()) return -1;
            file.seek(position); return file.read(buffer,offset,size);
        }
        @Override public long getSize() throws IOException { return file.length(); }
        @Override public void close() throws IOException { file.close(); }
    }
    public static void main(String[] args) {
        try {
            for (String path : args) {
                Bitmap bitmap;
                if (path.endsWith(".mp4")) {
                    try (Source source = new Source(path); MediaMetadataRetriever video = new MediaMetadataRetriever()) {
                        video.setDataSource(source);
                        long duration = Long.parseLong(video.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                        bitmap = video.getFrameAtTime(duration * 500, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                        if (duration <= 0 || bitmap == null) throw new IllegalStateException("No video frame: " + path);
                        System.out.println("VIDEO durationMs=" + duration + " width=" + video.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                            + " height=" + video.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
                    }
                } else bitmap = BitmapFactory.decodeFile(path);
                if (bitmap == null) throw new IllegalStateException("Decode failed: " + path);
                System.out.println("DECODE_PASS " + path + " " + bitmap.getWidth() + "x" + bitmap.getHeight());
                bitmap.recycle();
            }
            System.exit(0);
        } catch (Throwable error) { error.printStackTrace(System.out); System.exit(1); }
    }
}
