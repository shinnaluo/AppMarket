-dontwarn org.slf4j.helpers.SubstituteLogger

-keep class com.app.market.data.install.backend.root.RootBridgeMain {
    public static void main(java.lang.String[]);
}

-keep class com.app.market.install.InstallResultReceiver { *; }
-keep class com.app.market.install.InstallForegroundService { *; }
-keep class com.app.market.install.InstallNotificationActionReceiver { *; }

# 体积：把类压到根包、允许改访问权限、同签名方法重载复用
-repackageclasses ''
-allowaccessmodification
-overloadaggressively
