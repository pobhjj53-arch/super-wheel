# Android instantiates these entry points by name (including shortcuts.xml).
-keep,allowoptimization class com.superwheel.app.WheelApplication { public <init>(); }
-keep,allowoptimization class com.superwheel.app.ui.MainActivity { public <init>(); }
-keep,allowoptimization class com.superwheel.app.wheel.TransparentWheelActivity { public <init>(); }
-keep,allowoptimization class com.superwheel.app.trigger.WheelAccessibilityService { public <init>(); }
-keep,allowoptimization class com.superwheel.app.trigger.WheelTileService { public <init>(); }
-keep,allowoptimization class com.superwheel.app.trigger.WheelAppWidgetProvider { public <init>(); }
-keep,allowoptimization class androidx.core.content.FileProvider { public <init>(); }

# DataStore supplies consumer rules for its Preferences protobuf serializer.
