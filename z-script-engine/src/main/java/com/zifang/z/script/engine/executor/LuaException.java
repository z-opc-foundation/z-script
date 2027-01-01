package com.zifang.z.script.engine.executor;

public class LuaException extends RuntimeException {

    public LuaException(String message) {
        super(message);
    }

    public LuaException(String message, Throwable cause) {
        super(message, cause);
    }
}
