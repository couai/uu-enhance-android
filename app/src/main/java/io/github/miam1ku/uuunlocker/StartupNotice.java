package io.github.miam1ku.uuunlocker;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupWindow;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/** 启动免责声明浮层提示：非阻塞、自动消失，避免打断用户操作。 */
final class StartupNotice {

    static final String REPO_URL = "https://github.com/MiaM1ku/uu-enhance-android";

    private static final String MESSAGE =
            "本补丁为免费软件，仓库：" + REPO_URL + "\n"
                    + "如果付费购买请投诉并退款。本补丁仅供学习用途，请于24h内删除。";

    private static final long SHOW_DELAY_MS = 350L;
    private static final long AUTO_DISMISS_MS = 4000L;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static volatile boolean sInstalled;
    private static volatile boolean sCompleted;
    private static boolean sShowing;
    private static Runnable sPendingShow;
    private static Runnable sPendingDismiss;
    private static WeakReference<Activity> sPopupActivity;
    private static WeakReference<PopupWindow> sPopup;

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
                        if (!sCompleted) {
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
        if (sCompleted || act.isFinishing() || act.isDestroyed()) {
            return;
        }
        if (sShowing) {
            Activity prev = sPopupActivity == null ? null : sPopupActivity.get();
            // 若前一个提示所在的过渡/启动页已销毁，重新在新页面展示完整时长
            if (prev != null && prev != act && (prev.isFinishing() || prev.isDestroyed())) {
                dismissPopup(false);
            } else {
                return;
            }
        }
        if (sPendingShow != null) {
            MAIN.removeCallbacks(sPendingShow);
        }
        sPendingShow = () -> {
            sPendingShow = null;
            showPopup(act);
        };
        MAIN.postDelayed(sPendingShow, SHOW_DELAY_MS);
    }

    private static void showPopup(final Activity act) {
        if (sCompleted || sShowing || act.isFinishing() || act.isDestroyed()) {
            return;
        }
        View decor = act.getWindow() == null ? null : act.getWindow().getDecorView();
        if (decor == null || !decor.isAttachedToWindow()) {
            return;
        }
        try {
            TextView tv = new TextView(act);
            tv.setText(MESSAGE);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            tv.setLineSpacing(dp(act, 3), 1.0f);
            tv.setGravity(Gravity.CENTER);
            int padH = dp(act, 16);
            int padV = dp(act, 10);
            tv.setPadding(padH, padV, padH, padV);
            int maxWidth = Math.min(dp(act, 340), (int) (act.getResources().getDisplayMetrics().widthPixels * 0.9f));
            tv.setMaxWidth(maxWidth);

            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xE0202020);
            bg.setCornerRadius(dp(act, 14));
            tv.setBackground(bg);
            tv.setElevation(dp(act, 6));
            tv.setOnClickListener(v -> dismissPopup(true));

            PopupWindow popup = new PopupWindow(
                    tv,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    false);
            popup.setOutsideTouchable(false);
            popup.setAnimationStyle(android.R.style.Animation_Toast);

            sShowing = true;
            sPopupActivity = new WeakReference<>(act);
            sPopup = new WeakReference<>(popup);
            popup.showAtLocation(decor, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, dp(act, 72));

            sPendingDismiss = () -> dismissPopup(true);
            MAIN.postDelayed(sPendingDismiss, AUTO_DISMISS_MS);
        } catch (Throwable t) {
            sShowing = false;
            sPopupActivity = null;
            sPopup = null;
            Xlog.e("启动提示展示失败", t);
        }
    }

    private static void dismissPopup(boolean completed) {
        if (sPendingDismiss != null) {
            MAIN.removeCallbacks(sPendingDismiss);
            sPendingDismiss = null;
        }
        if (completed) {
            sCompleted = true;
        }
        sShowing = false;
        PopupWindow old = sPopup == null ? null : sPopup.get();
        sPopup = null;
        sPopupActivity = null;
        if (old != null) {
            try {
                if (old.isShowing()) {
                    old.dismiss();
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static int dp(Activity act, float value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, act.getResources().getDisplayMetrics()));
    }
}
