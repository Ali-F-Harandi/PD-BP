object AppConfig {
    const val compileSdkVersion = 36
    const val targetSdkVersion = compileSdkVersion
    const val minSdkVersion = 24
    const val ndkVersion = "28.0.13004108"

    // [WDS-BP] release train: every release MUST keep incrementing versionCode so
    // the stable-key-signed APK updates in place over any earlier WDS-BP install.
    const val versionCode = 42
    const val versionName = "0.8.0-bp1"
}
