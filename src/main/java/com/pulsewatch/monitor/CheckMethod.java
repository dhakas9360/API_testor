package com.pulsewatch.monitor;

/** HTTP methods a check may use. Only safe methods, because checks repeat automatically. */
public enum CheckMethod {
    GET,
    HEAD
}
