package com.prometis.appbuilder.app.workflow.merge;

final class MergeEnums {
    private MergeEnums() {
    }

    static <E extends Enum<E>> E parse(Class<E> type, Object value, String label) {
        if(value == null || String.valueOf(value).isBlank()) {
            return null;
        }
        String text = String.valueOf(value).trim();
        for(E constant : type.getEnumConstants()) {
            if(constant.name().equals(text)) {
                return constant;
            }
        }
        throw new IllegalArgumentException(label + " 값이 올바르지 않습니다. [" + text + "]");
    }
}
