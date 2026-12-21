package ste.uzzo.mcp.server.tools;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.lang.reflect.ParameterizedType;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.langchain4j.agent.tool.P;

/** Builds MCP schemas and validates JSON arguments for the simple Java types supported by tools. */
final class ToolParameters {

    private static final ObjectMapper JSON = new ObjectMapper();

    private ToolParameters() {
    }

    static List<ToolParameter> describe(Method method) {
        List<ToolParameter> parameters = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (Parameter parameter : method.getParameters()) {
            P annotation = parameter.getAnnotation(P.class);
            String name = annotation != null && !annotation.name().isBlank()
                ? annotation.name()
                : parameter.getName();
            if ((annotation == null || annotation.name().isBlank()) && !parameter.isNamePresent()) {
                throw new IllegalArgumentException("Parameter names require javac -parameters or @P(name=...)");
            }
            if (name.isBlank() || !names.add(name)) {
                throw new IllegalArgumentException("Parameter names must be non-empty and unique");
            }
            if (annotation != null && !P.NO_DEFAULT.equals(annotation.defaultValue())) {
                throw new IllegalArgumentException("@P default values are not supported");
            }
            String description = "";
            boolean required = true;
            if (annotation != null) {
                if (!annotation.value().isBlank() && !annotation.description().isBlank()) {
                    throw new IllegalArgumentException("@P value and description cannot both be set");
                }
                description = annotation.description().isBlank() ? annotation.value() : annotation.description();
                required = annotation.required();
            }
            Class<?> type = parameter.getType();
            Class<?> elementType = type == List.class ? elementTypeOf(parameter) : null;
            String schemaType = elementType == null ? schemaType(type) : "array";
            parameters.add(new ToolParameter(name, description, required, type, elementType, schemaType));
        }
        return List.copyOf(parameters);
    }

    static String schema(List<ToolParameter> parameters) {
        ObjectNode schema = JSON.createObjectNode();
        schema.put("type", "object");
        ObjectNode properties = schema.putObject("properties");
        var required = schema.putArray("required");
        for (ToolParameter parameter : parameters) {
            ObjectNode property = properties.putObject(parameter.name());
            property.put("type", parameter.schemaType());
            if (parameter.elementType() != null) {
                describeValue(property.putObject("items"), parameter.elementType());
            }
            if (!parameter.description().isBlank()) {
                property.put("description", parameter.description());
            }
            if (parameter.elementType() == null) {
                limitCharacter(property, parameter.javaType());
            }
            if (parameter.required()) {
                required.add(parameter.name());
            }
        }
        schema.put("additionalProperties", false);
        return schema.toString();
    }

    private static void describeValue(ObjectNode node, Class<?> type) {
        node.put("type", schemaType(type));
        limitCharacter(node, type);
    }

    private static void limitCharacter(ObjectNode node, Class<?> type) {
        if (type == char.class || type == Character.class) {
            node.put("minLength", 1);
            node.put("maxLength", 1);
        }
    }

    private static Class<?> elementTypeOf(Parameter parameter) {
        if (parameter.getParameterizedType() instanceof ParameterizedType generic
                && generic.getActualTypeArguments()[0] instanceof Class<?> element) {
            schemaType(element); // rejects unsupported elements
            return element;
        }
        throw new IllegalArgumentException("unsupported parameter type " + parameter.getParameterizedType().getTypeName());
    }

    static Method method(Class<?> type, String methodName, List<ToolParameter> parameters) throws NoSuchMethodException {
        Class<?>[] types = parameters.stream().map(ToolParameter::javaType).toArray(Class<?>[]::new);
        return type.getDeclaredMethod(methodName, types);
    }

    static Object[] arguments(String input, Method method, List<ToolParameter> parameters) {
        JsonNode node;
        try {
            node = input == null || input.isBlank() ? JSON.createObjectNode() : JSON.readTree(input);
        } catch (JsonProcessingException e) {
            throw new InvalidArgumentsException("arguments are not valid JSON");
        }
        if (node == null || !node.isObject()) {
            throw new InvalidArgumentsException("arguments must be a JSON object");
        }
        if (method.getParameterCount() != parameters.size()) {
            throw new IllegalStateException("Tool parameter metadata does not match its method");
        }

        Set<String> knownNames = new HashSet<>();
        parameters.forEach(parameter -> knownNames.add(parameter.name()));
        Iterator<String> suppliedNames = node.fieldNames();
        while (suppliedNames.hasNext()) {
            String name = suppliedNames.next();
            if (!knownNames.contains(name)) {
                throw new InvalidArgumentsException("unexpected argument '" + name + "'");
            }
        }

        Object[] arguments = new Object[parameters.size()];
        Class<?>[] types = method.getParameterTypes();
        for (int i = 0; i < parameters.size(); i++) {
            ToolParameter parameter = parameters.get(i);
            JsonNode value = node.get(parameter.name());
            if (value == null || value.isNull()) {
                if (parameter.required()) {
                    throw new InvalidArgumentsException("missing required argument '" + parameter.name() + "'");
                }
                arguments[i] = primitiveDefault(types[i]);
            } else if (parameter.elementType() != null) {
                arguments[i] = convertList(value, parameter.elementType(), parameter.name());
            } else {
                arguments[i] = convert(value, types[i], parameter.name());
            }
        }
        return arguments;
    }

    private static String schemaType(Class<?> type) {
        if (type == String.class || type == char.class || type == Character.class) {
            return "string";
        }
        if (type == boolean.class || type == Boolean.class) {
            return "boolean";
        }
        if (type == byte.class || type == Byte.class
                || type == short.class || type == Short.class
                || type == int.class || type == Integer.class
                || type == long.class || type == Long.class
                || type == BigInteger.class) {
            return "integer";
        }
        if (type == float.class || type == Float.class
                || type == double.class || type == Double.class
                || type == BigDecimal.class) {
            return "number";
        }
        throw new IllegalArgumentException("unsupported parameter type " + type.getTypeName());
    }

    private static List<Object> convertList(JsonNode value, Class<?> elementType, String name) {
        if (!value.isArray()) {
            throw wrongType(name, "an array");
        }
        List<Object> elements = new ArrayList<>();
        for (int i = 0; i < value.size(); i++) {
            JsonNode element = value.get(i);
            if (element.isNull()) {
                throw wrongType(name + "[" + i + "]", "not null");
            }
            elements.add(convert(element, elementType, name + "[" + i + "]"));
        }
        return elements;
    }

    private static Object convert(JsonNode value, Class<?> type, String name) {
        if (type == String.class && value.isTextual()) {
            return value.textValue();
        }
        if ((type == boolean.class || type == Boolean.class) && value.isBoolean()) {
            return value.booleanValue();
        }
        if (type == char.class || type == Character.class) {
            if (value.isTextual() && value.textValue().length() == 1) {
                return value.textValue().charAt(0);
            }
            throw wrongType(name, "a single character");
        }
        if (isInteger(type)) {
            if (!value.isIntegralNumber()) {
                throw wrongType(name, "an integer");
            }
            BigInteger number = value.bigIntegerValue();
            try {
                if (type == byte.class || type == Byte.class) {
                    return number.byteValueExact();
                }
                if (type == short.class || type == Short.class) {
                    return number.shortValueExact();
                }
                if (type == int.class || type == Integer.class) {
                    return number.intValueExact();
                }
                if (type == long.class || type == Long.class) {
                    return number.longValueExact();
                }
                return number;
            } catch (ArithmeticException e) {
                throw wrongType(name, "an in-range integer");
            }
        }
        if (isNumber(type)) {
            if (!value.isNumber()) {
                throw wrongType(name, "a number");
            }
            if (type == BigDecimal.class) {
                return value.decimalValue();
            }
            double number = value.doubleValue();
            if (type == float.class || type == Float.class) {
                float converted = (float) number;
                if (Float.isFinite(converted)) {
                    return converted;
                }
            } else if (Double.isFinite(number)) {
                return number;
            }
            throw wrongType(name, "an in-range number");
        }
        throw wrongType(name, schemaType(type));
    }

    private static boolean isInteger(Class<?> type) {
        return type == byte.class || type == Byte.class
            || type == short.class || type == Short.class
            || type == int.class || type == Integer.class
            || type == long.class || type == Long.class
            || type == BigInteger.class;
    }

    private static boolean isNumber(Class<?> type) {
        return type == float.class || type == Float.class
            || type == double.class || type == Double.class
            || type == BigDecimal.class;
    }

    private static Object primitiveDefault(Class<?> type) {
        if (type == boolean.class) {
            return false;
        }
        if (type == char.class) {
            return '\0';
        }
        if (type == byte.class) {
            return (byte) 0;
        }
        if (type == short.class) {
            return (short) 0;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == float.class) {
            return 0.0f;
        }
        if (type == double.class) {
            return 0.0d;
        }
        return null;
    }

    private static InvalidArgumentsException wrongType(String name, String expected) {
        return new InvalidArgumentsException("argument '" + name + "' must be " + expected);
    }

    static final class InvalidArgumentsException extends IllegalArgumentException {
        InvalidArgumentsException(String message) {
            super(message);
        }
    }
}
