package ink.icoding.onebot.qqgui.script;

import com.fasterxml.jackson.databind.JsonNode;

import java.lang.reflect.Array;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Keeps Graal values and the SDK's Jackson-2 JsonNode inside the script boundary. */
final class ScriptValueConverter {

    private static final int MAX_DEPTH = 32;
    private static final int MAX_ITEMS = 100_000;

    private ScriptValueConverter() {
    }

    static Object fromGuest(Object value) {
        return fromGuest(value, 0, new Counter());
    }

    static Object toPlainJava(Object value) {
        return toPlainJava(value, 0, new Counter());
    }

    private static Object fromGuest(Object value, int depth, Counter counter) {
        check(depth, counter);
        if (value == null) {
            return null;
        }
        return toPlainJava(value, depth, counter);
    }

    private static Object toPlainJava(Object value, int depth, Counter counter) {
        check(depth, counter);
        if (value == null || value instanceof String || value instanceof Boolean
                || value instanceof Integer || value instanceof Long || value instanceof Double
                || value instanceof Float || value instanceof Short || value instanceof Byte
                || value instanceof BigInteger || value instanceof BigDecimal) {
            return value;
        }
        if (value instanceof JsonNode node) {
            return fromJsonNode(node, depth + 1, counter);
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                check(depth, counter);
                result.put(String.valueOf(entry.getKey()), toPlainJava(entry.getValue(), depth + 1, counter));
            }
            return result;
        }
        if (value instanceof Collection<?> collection) {
            List<Object> result = new ArrayList<>(collection.size());
            for (Object item : collection) {
                result.add(toPlainJava(item, depth + 1, counter));
            }
            return result;
        }
        if (value.getClass().isArray()) {
            int size = Array.getLength(value);
            List<Object> result = new ArrayList<>(size);
            for (int index = 0; index < size; index++) {
                result.add(toPlainJava(Array.get(value, index), depth + 1, counter));
            }
            return result;
        }
        // Event payloads should already be maps. Unknown host objects are reduced
        // to text instead of crossing the Web/Graal boundary as live Java objects.
        return String.valueOf(value);
    }

    private static Object fromJsonNode(JsonNode node, int depth, Counter counter) {
        check(depth, counter);
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        if (node.isIntegralNumber()) {
            return node.canConvertToLong() ? node.longValue() : node.bigIntegerValue();
        }
        if (node.isFloatingPointNumber()) {
            return node.decimalValue();
        }
        if (node.isTextual()) {
            return node.textValue();
        }
        if (node.isArray()) {
            List<Object> result = new ArrayList<>(node.size());
            for (JsonNode child : node) {
                result.add(fromJsonNode(child, depth + 1, counter));
            }
            return result;
        }
        if (node.isObject()) {
            Map<String, Object> result = new LinkedHashMap<>();
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();
                result.put(field.getKey(), fromJsonNode(field.getValue(), depth + 1, counter));
            }
            return result;
        }
        return node.asText();
    }

    private static void check(int depth, Counter counter) {
        if (depth > MAX_DEPTH) {
            throw new IllegalArgumentException("Value nesting exceeds " + MAX_DEPTH);
        }
        if (++counter.value > MAX_ITEMS) {
            throw new IllegalArgumentException("Value contains too many items");
        }
    }

    private static final class Counter {
        private int value;
    }
}
