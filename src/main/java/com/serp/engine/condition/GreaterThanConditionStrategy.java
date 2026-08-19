package com.serp.engine.condition;

import java.math.BigDecimal;
import org.springframework.stereotype.Component;

@Component
public class GreaterThanConditionStrategy implements ConditionOperatorStrategy {

    @Override
    public String operatorName() {
        return "GREATER_THAN";
    }

    @Override
    public boolean apply(Object fieldValue, Object conditionValue) {
        if (fieldValue == null || conditionValue == null) {
            return false;
        }
        BigDecimal field = new BigDecimal(String.valueOf(fieldValue));
        BigDecimal condition = new BigDecimal(String.valueOf(conditionValue));
        return field.compareTo(condition) > 0;
    }
}
