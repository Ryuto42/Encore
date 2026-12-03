# リリースでは詳細ログを残さない
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}

# ML Kit はコンポーネントをリフレクションで生成する
-keep class com.google.mlkit.**.*Registrar { <init>(); }
