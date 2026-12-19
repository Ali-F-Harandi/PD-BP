package com.pokedaisy.app

/** Desktop stand-in for the app's leaveTouchMode: no touch mode here. */
fun leaveTouchMode(@Suppress("UNUSED_PARAMETER") activity: androidx.activity.ComponentActivity) {}
fun onTouchModeLeft(activity: androidx.activity.ComponentActivity, wanted: () -> Boolean, act: () -> Unit) = Unit
