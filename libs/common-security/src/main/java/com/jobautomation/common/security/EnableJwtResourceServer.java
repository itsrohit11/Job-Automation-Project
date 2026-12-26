package com.jobautomation.common.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.context.annotation.Import;

/**
 * Put on a servlet service's application class to require a valid JWT (HS256) on every request
 * except the paths listed in {@code app.security.public-paths} and the health endpoints.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Import(JwtResourceServerConfiguration.class)
public @interface EnableJwtResourceServer {}
