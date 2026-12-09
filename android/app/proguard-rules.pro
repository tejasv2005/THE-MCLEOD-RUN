# Keep the JS bridge — it is called by name from the web app.
-keepclassmembers class com.jaipur.deployment.MainActivity$Bridge {
    public *;
}
-keepattributes JavascriptInterface
