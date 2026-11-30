package com.szammam.api.docs;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Error {@code code}s an endpoint can answer with, beyond the ones every endpoint gets
 * (400 for a body, 401/403 when signed in). {@link OpenApiConfig} turns them into problem
 * responses grouped by HTTP status. A code whose status depends on the endpoint is
 * written as {@code "409 email_required"}.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface ApiErrors {

	String[] value();

}
