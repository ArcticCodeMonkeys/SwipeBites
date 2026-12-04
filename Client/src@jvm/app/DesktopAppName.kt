package com.example.cs346_project.app

/**
 * Names the app in the macOS menu bar and dock, which otherwise show the main
 * class ("MainKt") and the launcher ("java"). Call it first thing in `main`:
 * macOS reads the name once, when AWT starts.
 */
fun setDesktopAppName(name: String = "SwipeBites") {
    System.setProperty("apple.awt.application.name", name)
}
