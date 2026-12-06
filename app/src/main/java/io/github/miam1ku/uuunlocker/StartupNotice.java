package io.github.miam1ku.uuunlocker;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/** 启动免责声明弹窗：每个进程启动展示一次，直至用户确认。 */
final class StartupNotice {

    static final String REPO_URL = "https://github.com/MiaM1ku/uu-enhance-android";

    private static final String TITLE = "使用须知";
    private static final String MESSAGE =
            "本补丁为免费软件，仓库：" + REPO_URL + "\n"
                    + "如果付费购买请投诉并退款。\n\n"
                    + "本补丁仅供学习用途，请于24h内删除。";

    private static final long SHOW_DELAY_MS = 350L;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static volatile boolean sInstalled;
    private static volatile boolean sAcknowledged;
    private static boolean sShowing;
    private static Runnable sPendingTask;
    private static WeakReference<Activity> sDialogActivity;
    private static WeakReference<AlertDialog> sDialog;

    private StartupNotice() {
    }

    static void install(XposedModule mod) {
        if (sInstalled) {
            return;
        }
        sInstalled = true;
        try {
            Method onResume = Activity.class.getDeclaredMethod("onResume");
            mod.hook(onResume)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        if (!sAcknowledged) {
                            Object self = chain.getThisObject();
                            if (self instanceof Activity) {
                                onActivityResumed((Activity) self);
                            }
                        }
                        return result;
                    });
            Xlog.i("启动提示 hook 已安装");
        } catch (Throwable t) {
            Xlog.e("启动提示 hook 安装失败", t);
        }
    }

    private static void onActivityResumed(final Activity act) {
        MAIN.post(() -> scheduleOnMain(act));
    }

    private static void scheduleOnMain(final Activity act) {
        if (sAcknowledged || act.isFinishing() || act.isDestroyed()) {
            return;
        }
        if (sShowing) {
            Activity prev = sDialogActivity == null ? null : sDialogActivity.get();
            // 若前一个弹窗所在的过渡/启动页已销毁，重新在新页面展示直到用户确认
            if (prev != null && prev != act && (prev.isFinishing() || prev.isDestroyed())) {
                dismissOldDialog();
                sShowing = false;
            } else {
                return;
            }
        }
        if (sPendingTask != null) {
            MAIN.removeCallbacks(sPendingTask);
        }
        sPendingTask = () -> {
            sPendingTask = null;
            showDialog(act);
        };
        MAIN.postDelayed(sPendingTask, SHOW_DELAY_MS);
    }

    private static void showDialog(final Activity act) {
        if (sAcknowledged || sShowing || act.isFinishing() || act.isDestroyed()) {
            return;
        }
        try {
            AlertDialog dialog = new AlertDialog.Builder(
                    act, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
                    .setTitle(TITLE)
                    .setMessage(MESSAGE)
                    .setCancelable(false)
                    .setPositiveButton("我知道了", (d, which) -> markAcknowledged())
                    .setNeutralButton("打开仓库", (d, which) -> {
                        markAcknowledged();
                        openRepo(act);
                    })
                    .create();
            sShowing = true;
            sDialogActivity = new WeakReference<>(act);
            sDialog = new WeakReference<>(dialog);
            dialog.show();
        } catch (Throwable t) {
            sShowing = false;
            sDialogActivity = null;
            sDialog = null;
            Xlog.e("启动弹窗展示失败", t);
        }
    }

    private static void markAcknowledged() {
        sAcknowledged = true;
        sShowing = false;
        sDialogActivity = null;
        sDialog = null;
    }

    private static void dismissOldDialog() {
        AlertDialog old = sDialog == null ? null : sDialog.get();
        sDialog = null;
        sDialogActivity = null;
        if (old != null) {
            try {
                old.dismiss();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void openRepo(Activity act) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(REPO_URL));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            act.startActivity(intent);
        } catch (Throwable t) {
            Xlog.e("打开仓库链接失败", t);
        }
    }
}
