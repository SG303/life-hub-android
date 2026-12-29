# Glance creates the widget's actions by reflection, but its own rule keeps only the classes.
# Without this, checking off a task and refreshing do nothing in release builds.
-keepclassmembers class * implements androidx.glance.appwidget.action.ActionCallback {
    <init>();
}
