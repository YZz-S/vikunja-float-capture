package io.github.yzzs.vikunjafloat;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Alarm tick + boot re-arm for the background task watcher. */
public class CheckReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(final Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        android.util.Log.i("VKFloat", "CheckReceiver " + action);
        // (Re)arm the repeating alarm — also needed after reboot since alarms are cleared.
        Watcher.schedule(context);
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)) {
            return;
        }
        final PendingResult pr = goAsync();
        new Thread(new Runnable() {
            public void run() {
                try {
                    Watcher.checkAndNotify(context.getApplicationContext());
                } catch (Exception ignored) {
                } finally {
                    pr.finish();
                }
            }
        }).start();
    }
}
