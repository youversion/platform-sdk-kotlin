package com.youversion.platform.core.di

/**
 * Marks a declaration that is public only so the SDK's own modules can share it. Apps must not use it: it can
 * change or disappear in any release, and using it without opting in is a compile error.
 */
@RequiresOptIn(level = RequiresOptIn.Level.ERROR, message = "Internal library API, do not use.")
@Retention(AnnotationRetention.BINARY)
@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.TYPEALIAS,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.FIELD,
    AnnotationTarget.CONSTRUCTOR,
)
public annotation class PlatformInternalApi
