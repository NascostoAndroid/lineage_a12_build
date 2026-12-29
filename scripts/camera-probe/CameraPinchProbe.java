import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.MotionEvent;
import java.lang.reflect.Method;

/** ADB-shell UI diagnostic: inject a two-finger gesture without changing app permissions. */
public final class CameraPinchProbe {
    private static Object manager;
    private static Method inject;
    private static void send(long down, int action, float span, int count) throws Exception {
        MotionEvent.PointerProperties[] properties = new MotionEvent.PointerProperties[count];
        MotionEvent.PointerCoords[] coordinates = new MotionEvent.PointerCoords[count];
        for (int i = 0; i < count; i++) {
            properties[i] = new MotionEvent.PointerProperties();
            properties[i].id = i; properties[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            coordinates[i] = new MotionEvent.PointerCoords();
            coordinates[i].x = 360 + (i == 0 ? -span / 2 : span / 2);
            coordinates[i].y = 500; coordinates[i].pressure = 1; coordinates[i].size = 0.1f;
        }
        MotionEvent event = MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,count,
            properties,coordinates,0,0,1,1,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
        try {
            if (!Boolean.TRUE.equals(inject.invoke(manager,event,2))) throw new IllegalStateException("Input injection rejected");
        } finally { event.recycle(); }
    }
    public static void main(String[] args) {
        try { run(args); }
        catch (Throwable error) { error.printStackTrace(System.out); System.exit(1); }
    }
    private static void run(String[] args) throws Exception {
        if (android.os.Process.myUid() != 2000) throw new SecurityException("Run as adb shell");
        System.out.println("PINCH_START");
        float start=Float.parseFloat(args[0]), end=Float.parseFloat(args[1]);
        if (!(start >= 80 && start <= 550 && end >= 80 && end <= 550)) throw new IllegalArgumentException("Span outside A12 preview");
        Class<?> type=Class.forName("android.hardware.input.InputManagerGlobal");
        manager=type.getMethod("getInstance").invoke(null);
        inject=type.getMethod("injectInputEvent",InputEvent.class,int.class);
        long down=SystemClock.uptimeMillis();
        send(down,MotionEvent.ACTION_DOWN,start,1);
        send(down,MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),start,2);
        for (int i=1;i<=30;i++) {
            send(down,MotionEvent.ACTION_MOVE,start+(end-start)*i/30f,2);
            Thread.sleep(25);
        }
        send(down,MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT),end,2);
        send(down,MotionEvent.ACTION_UP,end,1);
        System.out.println("PINCH_DELIVERED ratio="+(end/start));
        System.exit(0);
    }
}
