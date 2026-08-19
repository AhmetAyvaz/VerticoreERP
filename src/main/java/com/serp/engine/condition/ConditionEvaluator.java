package com.serp.engine.condition;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.serp.engine.PostingContext;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.springframework.stereotype.Service;

/**
 * posting_rules.condition_json'i degerlendirir. Desteklenen sekiller:
 * {"all": [...]} (VE), {"any": [...]} (VEYA) ya da tek bir kosul nesnesi
 * ({"field":...,"operator":...,"value":...}). Bos/null condition_json her
 * zaman esler (kosulsuz kural).
 */
@Service
public class ConditionEvaluator {

    private final Map<String, ConditionOperatorStrategy> strategiesByOperator;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public ConditionEvaluator(List<ConditionOperatorStrategy> strategies) {
        this.strategiesByOperator =
                strategies.stream().collect(Collectors.toMap(ConditionOperatorStrategy::operatorName, Function.identity()));
    }

    public boolean evaluate(String conditionJson, PostingContext context) {
        if (conditionJson == null || conditionJson.isBlank()) {
            return true;
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(conditionJson);
        } catch (Exception e) {
            throw new IllegalArgumentException("Gecersiz condition_json: " + conditionJson, e);
        }
        return evaluateNode(root, context);
    }

    private boolean evaluateNode(JsonNode node, PostingContext context) {
        if (node.has("all")) {
            return allMatch(node.get("all"), context, true);
        }
        if (node.has("any")) {
            return allMatch(node.get("any"), context, false);
        }
        return evaluateSingleCondition(node, context);
    }

    private boolean allMatch(JsonNode conditionsArray, PostingContext context, boolean isAnd) {
        List<JsonNode> conditions =
                StreamSupport.stream(conditionsArray.spliterator(), false).collect(Collectors.toList());
        if (isAnd) {
            return conditions.stream().allMatch(c -> evaluateNode(c, context));
        }
        return conditions.stream().anyMatch(c -> evaluateNode(c, context));
    }

    private boolean evaluateSingleCondition(JsonNode condition, PostingContext context) {
        String field = condition.get("field").asText();
        String operator = condition.get("operator").asText();
        Object conditionValue = toJavaValue(condition.get("value"));

        ConditionOperatorStrategy strategy = strategiesByOperator.get(operator);
        if (strategy == null) {
            throw new IllegalArgumentException("Desteklenmeyen operator: " + operator);
        }
        return strategy.apply(context.getField(field), conditionValue);
    }

    private Object toJavaValue(JsonNode valueNode) {
        if (valueNode == null || valueNode.isNull()) {
            return null;
        }
        if (valueNode.isArray()) {
            return StreamSupport.stream(valueNode.spliterator(), false)
                    .map(JsonNode::asText)
                    .collect(Collectors.toList());
        }
        if (valueNode.isNumber()) {
            return valueNode.decimalValue();
        }
        return valueNode.asText();
    }
}
