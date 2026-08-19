package com.serp.engine.condition;

import org.springframework.stereotype.Component;

@Component
public class NotEqualsConditionStrategy implements ConditionOperatorStrategy {

    private final EqualsConditionStrategy equalsConditionStrategy = new EqualsConditionStrategy();

    @Override
    public String operatorName() {
        return "NOT_EQUALS";
    }

    @Override
    public boolean apply(Object fieldValue, Object conditionValue) {
        return !equalsConditionStrategy.apply(fieldValue, conditionValue);
    }
}
