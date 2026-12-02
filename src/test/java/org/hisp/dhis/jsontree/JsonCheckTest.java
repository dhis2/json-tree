package org.hisp.dhis.jsontree;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrowsExactly;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for the {@link JsonCheck} mixin.
 *
 * <p>Both {@link JsonNode} and {@link JsonValue} mix in {@code JsonCheck}. As the mixin
 * is generic the tests exercise the same API on both interfaces.
 */
class JsonCheckTest {

  // ------------------------------------------------------------------
  // asMixed()
  // ------------------------------------------------------------------

  @Test
  void testAsMixed_JsonNode_ReturnsSelf() {
    JsonNode node = JsonNode.of("123");
    assertSame(node, node.asMixed());
  }

  @Test
  void testAsMixed_JsonValue_ReturnsJsonMixed() {
    JsonValue value = JsonValue.of("123");
    JsonMixed mixed = value.asMixed();
    assertNotNull(mixed);
    assertEquals(123, mixed.intValue());
  }

  // ------------------------------------------------------------------
  // check(Predicate, Supplier)
  // ------------------------------------------------------------------

  @Test
  void testCheck_PredicateSupplier_Pass_DoesNotInvokeSupplier() {
    AtomicBoolean called = new AtomicBoolean();
    JsonMixed n = JsonMixed.of("123");
    JsonMixed result =
        n.check(
            JsonProbe::isNumber,
            () -> {
              called.set(true);
              return new IllegalStateException("boom");
            });
    assertSame(n, result);
    assertFalse(called.get());
  }

  @Test
  void testCheck_PredicateSupplier_Fail_ThrowsSuppliedException() {
    IllegalStateException expected = new IllegalStateException("custom");
    JsonMixed s = JsonMixed.of("\"123\"");
    IllegalStateException actual =
        assertThrowsExactly(
            IllegalStateException.class,
            () -> s.check(JsonProbe::isNumber, () -> expected));
    assertSame(expected, actual);
  }

  @Test
  void testCheck_PredicateSupplier_CheckedException_JsonValue() {
    JsonValue v = JsonValue.of("\"x\"");
    IOException ex =
        assertThrowsExactly(
            IOException.class, () -> v.check(JsonProbe::isNumber, () -> new IOException("nope")));
    assertEquals("nope", ex.getMessage());
  }

  @Test
  void testCheck_PredicateSupplier_JsonNode() {
    JsonNode n = JsonNode.of("42");
    assertSame(n, n.check(JsonProbe::isNumber, () -> new IllegalStateException("fail")));
  }

  // ------------------------------------------------------------------
  // check(Predicate, Function)
  // ------------------------------------------------------------------

  @Test
  void testCheck_PredicateFunction_Pass_DoesNotInvokeFunction() {
    AtomicBoolean called = new AtomicBoolean();
    JsonMixed n = JsonMixed.of("123");
    JsonMixed result =
        n.check(
            JsonProbe::isNumber,
            self -> {
              called.set(true);
              return new IllegalStateException("boom");
            });
    assertSame(n, result);
    assertFalse(called.get());
  }

  @Test
  void testCheck_PredicateFunction_Fail_PassesSelfToFunction() {
    JsonMixed n = JsonMixed.of("\"foo\"");
    AtomicReference<JsonProbe> received = new AtomicReference<>();
    IllegalStateException ex =
        assertThrowsExactly(
            IllegalStateException.class,
            () ->
                n.check(
                    JsonProbe::isNumber,
                    self -> {
                      received.set(self);
                      return new IllegalStateException("not a number");
                    }));
    assertEquals("not a number", ex.getMessage());
    assertSame(n, received.get());
  }

  @Test
  void testCheck_PredicateFunction_CheckedException() {
    JsonValue v = JsonValue.of("\"x\"");
    IOException ex =
        assertThrowsExactly(
            IOException.class, () -> v.check(JsonProbe::isNumber, self -> new IOException("no")));
    assertEquals("no", ex.getMessage());
  }

  // ------------------------------------------------------------------
  // check(JsonNodeType)
  // ------------------------------------------------------------------

  @Test
  void testCheck_NodeType_Pass_AllTypes() {
    for (String json : new String[] {"123", "\"x\"", "true", "null", "{}", "[]"}) {
      JsonMixed n = JsonMixed.of(json);
      assertSame(n, n.check(n.type()), "for: " + json);
    }
  }

  @Test
  void testCheck_NodeType_Fail() {
    JsonMixed s = JsonMixed.of("\"123\"");
    IllegalArgumentException ex =
        assertThrowsExactly(
            IllegalArgumentException.class, () -> s.check(JsonNodeType.NUMBER));
    assertEquals("Unexpected STRING value at (root): expected NUMBER", ex.getMessage());
  }

  @Test
  void testCheck_NodeType_Fail_Object() {
    JsonMixed o = JsonMixed.of("{}");
    IllegalArgumentException ex =
        assertThrowsExactly(IllegalArgumentException.class, () -> o.check(JsonNodeType.ARRAY));
    assertEquals("Unexpected OBJECT value at (root): expected ARRAY", ex.getMessage());
  }

  @Test
  void testCheck_NodeType_JsonNode() {
    JsonNode n = JsonNode.of("[1,2,3]");
    assertSame(n, n.check(JsonNodeType.ARRAY));
    assertThrowsExactly(IllegalArgumentException.class, () -> n.check(JsonNodeType.OBJECT));
  }

  @Test
  void testCheck_NodeType_UndefinedValue() {
    JsonValue missing = JsonValue.of("{}").asObject().get("missing");
    IllegalArgumentException ex =
        assertThrowsExactly(
            IllegalArgumentException.class, () -> missing.check(JsonNodeType.NUMBER));
    assertEquals("Missing value at .missing: expected NUMBER", ex.getMessage());
  }

  // ------------------------------------------------------------------
  // check(Predicate)
  // ------------------------------------------------------------------

  @Test
  void testCheck_PredicateOnly_Pass() {
    JsonMixed n = JsonMixed.of("123");
    assertSame(n, n.check(JsonProbe::isNumber));
  }

  @Test
  void testCheck_PredicateOnly_Fail_SimpleValueIncludesToString() {
    JsonMixed n = JsonMixed.of("1.2");
    IllegalArgumentException ex =
        assertThrowsExactly(
            IllegalArgumentException.class, () -> n.check(JsonValue::isInteger));
    assertEquals("Unexpected NUMBER value at (root): 1.2", ex.getMessage());
  }

  @Test
  void testCheck_PredicateOnly_Fail_StringIncludesQuotedValue() {
    JsonMixed s = JsonMixed.of("\"foo\"");
    IllegalArgumentException ex =
        assertThrowsExactly(IllegalArgumentException.class, () -> s.check(JsonProbe::isNumber));
    assertEquals("Unexpected STRING value at (root): \"foo\"", ex.getMessage());
  }

  @Test
  void testCheck_PredicateOnly_Fail_BooleanIncludesValue() {
    JsonMixed b = JsonMixed.of("true");
    IllegalArgumentException ex =
        assertThrowsExactly(IllegalArgumentException.class, () -> b.check(JsonProbe::isNumber));
    assertEquals("Unexpected BOOLEAN value at (root): true", ex.getMessage());
  }

  @Test
  void testCheck_PredicateOnly_Fail_JsonNullIncludesValue() {
    JsonMixed n = JsonMixed.of("null");
    IllegalArgumentException ex =
        assertThrowsExactly(IllegalArgumentException.class, () -> n.check(JsonProbe::isNumber));
    assertEquals("Unexpected NULL value at (root): null", ex.getMessage());
  }

  @Test
  void testCheck_PredicateOnly_Fail_ObjectOmitsToString() {
    JsonMixed o = JsonMixed.of("{\"a\":1}");
    IllegalArgumentException ex =
        assertThrowsExactly(IllegalArgumentException.class, () -> o.check(JsonProbe::isNumber));
    assertEquals("Unexpected OBJECT value at (root)", ex.getMessage());
  }

  @Test
  void testCheck_PredicateOnly_Fail_ArrayOmitsToString() {
    JsonMixed a = JsonMixed.of("[1,2,3]");
    IllegalArgumentException ex =
        assertThrowsExactly(IllegalArgumentException.class, () -> a.check(JsonProbe::isNumber));
    assertEquals("Unexpected ARRAY value at (root)", ex.getMessage());
  }

  @Test
  void testCheck_PredicateOnly_Fail_UndefinedValue() {
    JsonValue missing = JsonValue.of("{}").asObject().get("missing");
    IllegalArgumentException ex =
        assertThrowsExactly(IllegalArgumentException.class, () -> missing.check(JsonProbe::isNumber));
    assertEquals("Missing value at .missing", ex.getMessage());
  }

  @Test
  void testCheck_PredicateOnly_JsonNode() {
    JsonNode n = JsonNode.of("123");
    assertSame(n, n.check(JsonProbe::isNumber));
  }

  @Test
  void testCheck_PredicateOnly_JsonNodeNull() {
    JsonNode n = JsonNode.NULL;
    IllegalArgumentException ex =
        assertThrowsExactly(IllegalArgumentException.class, () -> n.check(JsonProbe::isNumber));
    assertEquals("Unexpected NULL value at (root): null", ex.getMessage());
  }

  // ------------------------------------------------------------------
  // check(Predicate, CharSequence)
  // ------------------------------------------------------------------

  @Test
  void testCheck_PredicateMessage_Pass() {
    JsonMixed n = JsonMixed.of("123");
    assertSame(n, n.check(JsonProbe::isNumber, "must be a number"));
  }

  @Test
  void testCheck_PredicateMessage_Fail() {
    JsonMixed s = JsonMixed.of("\"foo\"");
    IllegalArgumentException ex =
        assertThrowsExactly(
            IllegalArgumentException.class, () -> s.check(JsonProbe::isNumber, "must be a number"));
    assertEquals("Unexpected STRING value at (root): must be a number", ex.getMessage());
  }

  @Test
  void testCheck_PredicateMessage_Fail_Object() {
    JsonMixed o = JsonMixed.of("{}");
    IllegalArgumentException ex =
        assertThrowsExactly(
            IllegalArgumentException.class, () -> o.check(JsonProbe::isNumber, "want number"));
    assertEquals("Unexpected OBJECT value at (root): want number", ex.getMessage());
  }

  @Test
  void testCheck_PredicateMessage_Fail_EmptyMessage() {
    JsonMixed s = JsonMixed.of("\"foo\"");
    IllegalArgumentException ex =
        assertThrowsExactly(
            IllegalArgumentException.class, () -> s.check(JsonProbe::isNumber, ""));
    assertEquals("Unexpected STRING value at (root)", ex.getMessage());
  }

  @Test
  void testCheck_PredicateMessage_Fail_UndefinedValue() {
    JsonValue missing = JsonValue.of("{}").asObject().get("missing");
    IllegalArgumentException ex =
        assertThrowsExactly(
            IllegalArgumentException.class,
            () -> missing.check(JsonProbe::isNumber, "must be a number"));
    assertEquals("Missing value at .missing: must be a number", ex.getMessage());
  }

  @Test
  void testCheck_PredicateMessage_JsonNode() {
    JsonNode n = JsonNode.of("[]");
    assertSame(n, n.check(JsonProbe::isArray, "must be array"));
    assertThrowsExactly(
        IllegalArgumentException.class, () -> n.check(JsonProbe::isObject, "must be object"));
  }

  // ------------------------------------------------------------------
  // Chaining
  // ------------------------------------------------------------------

  @Test
  void testCheck_Chaining() {
    int result =
        JsonMixed.of("123")
            .check(JsonProbe::isNumber, "must be number type")
            .check(JsonValue::isInteger)
            .intValue();
    assertEquals(123, result);
  }

  @Test
  void testCheck_Chaining_StopsAtFirstFailure() {
    AtomicBoolean secondCheckInvoked = new AtomicBoolean();
    JsonMixed s = JsonMixed.of("\"foo\"");
    IllegalArgumentException ex =
        assertThrowsExactly(
            IllegalArgumentException.class,
            () ->
                s.check(JsonProbe::isNumber)
                    .check(
                        v -> {
                          secondCheckInvoked.set(true);
                          return true;
                        }));
    assertTrue(ex.getMessage().contains("STRING"), "was: " + ex.getMessage());
    assertFalse(secondCheckInvoked.get());
  }

  // ------------------------------------------------------------------
  // Nested paths in error messages
  // ------------------------------------------------------------------

  @Test
  void testCheck_ErrorPath_Nested() {
    JsonMixed root = JsonMixed.of("{\"a\":{\"b\":\"x\"}}");
    JsonValue b = root.asObject().get("a").asObject().get("b");
    IllegalArgumentException ex =
        assertThrowsExactly(IllegalArgumentException.class, () -> b.check(JsonProbe::isNumber));
    assertEquals("Unexpected STRING value at .a.b: \"x\"", ex.getMessage());
  }

  @Test
  void testCheck_JsonNode_NestedPath() {
    JsonNode root = JsonNode.of("{\"a\":{\"b\":true}}");
    JsonNode b = root.get("a").get("b");
    IllegalArgumentException ex =
        assertThrowsExactly(IllegalArgumentException.class, () -> b.check(JsonNodeType.NUMBER));
    assertEquals("Unexpected BOOLEAN value at .a.b: expected NUMBER", ex.getMessage());
  }

  // ------------------------------------------------------------------
  // Availability on both interfaces
  // ------------------------------------------------------------------

  @Test
  void testCheck_AvailableOnBothInterfaces() {
    JsonNode node = JsonNode.of("123");
    JsonValue value = JsonValue.of("123");
    assertNotNull(node.check(JsonProbe::isNumber));
    assertNotNull(value.check(JsonProbe::isNumber));
  }

  @Test
  void testCheck_NodeTypeMessage_Fail() {
    JsonMixed s = JsonMixed.of("\"123\"");
    IllegalArgumentException ex =
        assertThrowsExactly(IllegalArgumentException.class,
            () -> s.check(JsonNodeType.NUMBER, "must be a number"));
    assertEquals("Unexpected STRING value at (root): must be a number", ex.getMessage());
  }

  @Test
  void testCheck_NodeTypeSupplier_Pass_DoesNotInvoke() {
    AtomicBoolean called = new AtomicBoolean();
    JsonMixed n = JsonMixed.of("123");
    assertSame(n, n.check(JsonNodeType.NUMBER, () -> { called.set(true); return new IllegalStateException(); }));
    assertFalse(called.get());
  }

  @Test
  void testCheck_NodeTypeSupplier_Fail_ThrowsSupplied() {
    IllegalStateException expected = new IllegalStateException("custom");
    JsonMixed s = JsonMixed.of("\"123\"");
    assertSame(expected,
        assertThrowsExactly(IllegalStateException.class,
            () -> s.check(JsonNodeType.NUMBER, () -> expected)));
  }

  @Test
  void testCheck_NodeTypeFunction_Fail_PassesSelf() {
    JsonMixed s = JsonMixed.of("\"123\"");
    AtomicReference<JsonProbe> received = new AtomicReference<>();
    assertThrowsExactly(IllegalStateException.class,
        () -> s.check(JsonNodeType.NUMBER, self -> { received.set(self); return new IllegalStateException("no"); }));
    assertSame(s, received.get());
  }
}