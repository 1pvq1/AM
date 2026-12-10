package com.example.androidmaiden

class JVMPlatform : Platform {
    override val isDesktop = true
    override val name: String = "Java ${System.getProperty("java.version")}"
}

actual fun getPlatform(): Platform = JVMPlatform()