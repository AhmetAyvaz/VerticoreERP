package com.serp.engine.condition;

/**
 * condition_json icindeki "operator" degerlerinden her biri icin bir Strategy
 * implementasyonu (EQUALS, NOT_EQUALS, GREATER_THAN, LESS_THAN, IN - bkz.
 * serp-spec.md SS9.3).
 */
public interface ConditionOperatorStrategy {

    String operatorName();

    boolean apply(Object fieldValue, Object conditionValue);
}
