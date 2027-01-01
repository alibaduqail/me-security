package dev.ae2security.gametest;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Marks a {@code static void method(GameTestHelper)} as a game test. Minecraft no longer has its own annotation. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@interface GameTest {
    int timeoutTicks() default 100;
}
