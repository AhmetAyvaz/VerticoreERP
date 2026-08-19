package com.serp.engine.condition;

import java.util.Collection;
import org.springframework.stereotype.Component;

@Component
public class InConditionStrategy implements ConditionOperatorStrategy {

    @Override
    public String operatorName() {
        return "IN";
    }

    @Override
    public boolean apply(Object fieldValue, Object conditionValue) {
        if (fieldValue == null || !(conditionValue instanceof Collection<?> options)) {
            return false;
        }
        return options.stream().anyMatch(option -> String.valueOf(fieldValue).equals(String.valueOf(option)));
    }
}
