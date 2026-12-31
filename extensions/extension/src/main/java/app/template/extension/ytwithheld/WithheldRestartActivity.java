package app.template.extension.ytwithheld;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.Log;

/**
 * Runs in a separate process ({@code :ytwithheld_restart}) so it survives
 * killing the main YouTube process and can relaunch YouTube cleanly from a
 * foreground activity without hitting Android background activity launch limits.
 */
public final class WithheldRestartActivity extends Activity {

    private static final String TAG = "YTWithheld";
    static final String EXTRA_MAIN_PID = "extra_main_pid";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        int mainPid = getIntent().getIntExtra(EXTRA_MAIN_PID, -1);
        int myPid = Process.myPid();
        if (mainPid > 0 && mainPid != myPid) {
            try {
                Process.killProcess(mainPid);
            } catch (Throwable t) {
                Log.w(TAG, "Failed to kill main process " + mainPid, t);
            }
        }

        // Give the system a brief moment to tear down the old process before
        // launching the app fresh from this foreground helper process.
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            try {
                Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(launch);
                }
            } catch (Throwable t) {
                Log.w(TAG, "Failed to relaunch app", t);
            } finally {
                finish();
                overridePendingTransition(0, 0);
                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    Process.killProcess(Process.myPid());
                    System.exit(0);
                }, 100);
            }
        }, 200);
    }
}
