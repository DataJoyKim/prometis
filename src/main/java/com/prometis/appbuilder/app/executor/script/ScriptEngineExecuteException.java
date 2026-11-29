package com.prometis.appbuilder.app.executor.script;

public class ScriptEngineExecuteException extends Exception {
    public ScriptEngineExecuteException(Exception e) {
        super(e);
    }

    public ScriptEngineExecuteException(String message) {
        super(message);
    }
}
