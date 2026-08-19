package com.serp.engine.condition;

import java.util.Objects;
import org.springframework.stereotype.Component;

@Component
public class EqualsConditionStrategy implements ConditionOperatorStrategy {

    @Override
    public String operatorName() {
        return "EQUALS";
    }

    @Override
    public boolean apply(Object fieldValue, Object conditionValue) {
        if (fieldValue == null || conditionValue == null) {
            return Objects.equals(fieldValue, conditionValue);
        }
        return String.valueOf(fieldValue).equals(String.valueOf(conditionValue));
    }
}
