package android.accessibilityservice;
// Signatures publiques API 30, pour compiler sans le SDK complet. Jamais incluses dans l'APK.
import android.content.Intent; import android.graphics.ColorSpace; import android.hardware.HardwareBuffer; import android.os.Handler; import android.os.IBinder;
import android.view.accessibility.*; import java.util.List; import java.util.concurrent.Executor;
public abstract class AccessibilityService extends android.app.Service {
  public static final int GLOBAL_ACTION_BACK=1, GLOBAL_ACTION_HOME=2, GLOBAL_ACTION_RECENTS=3, GLOBAL_ACTION_NOTIFICATIONS=4, GLOBAL_ACTION_QUICK_SETTINGS=5;
  public abstract void onAccessibilityEvent(AccessibilityEvent e);
  public abstract void onInterrupt();
  protected void onServiceConnected(){}
  public List<AccessibilityWindowInfo> getWindows(){return null;}
  public AccessibilityNodeInfo getRootInActiveWindow(){return null;}
  public final boolean performGlobalAction(int a){return false;}
  public final boolean dispatchGesture(GestureDescription g, GestureResultCallback c, Handler h){return false;}
  public void takeScreenshot(int display, Executor ex, TakeScreenshotCallback cb){}
  public final IBinder onBind(Intent i){return null;}
  public static abstract class GestureResultCallback { public void onCompleted(GestureDescription g){} public void onCancelled(GestureDescription g){} }
  public interface TakeScreenshotCallback { void onSuccess(ScreenshotResult r); void onFailure(int code); }
  public static final class ScreenshotResult { public HardwareBuffer getHardwareBuffer(){return null;} public ColorSpace getColorSpace(){return null;} }
}
