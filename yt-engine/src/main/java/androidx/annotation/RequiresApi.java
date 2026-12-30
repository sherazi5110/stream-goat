package androidx.annotation;

/** Android's annotation, for the engine's sources. */
@java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.CLASS)
public @interface RequiresApi { int value() default 1; int api() default 1; }
