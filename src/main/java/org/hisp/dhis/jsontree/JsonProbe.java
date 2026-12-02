package org.hisp.dhis.jsontree;

import org.hisp.dhis.jsontree.internal.TerminalOp;

/**
 * A JSON unit that can be tested for fundamental properties.
 * <p>
 * It is the common API of {@link JsonValue} and {@link JsonNode}.
 *
 * @see JsonValue
 * @see JsonNode
 *
 * @author Jan Bernitt
 * @since 1.9
 */
public interface JsonProbe extends Textual {

  JsonPath path();

  JsonNodeType type();

  default boolean exists() { return true; }

  /**
   * @return true if this JSON node either does not exist at all or is defined as JSON {@code null},
   *     otherwise false
   */
  @TerminalOp(canBeUndefined = true)
  default boolean isUndefined() {
    return !exists() || isNull();
  }

  /**
   * @return true if this node is the root of the tree, false otherwise
   * @since 0.6
   */
  default boolean isRoot() {
    return path().isEmpty();
  }

  /**
   * @return true if the value exists and is defined JSON {@code null}
   * @throws JsonPathException in case this value does not exist in the JSON document
   */
  @TerminalOp(canBeNull = true)
  default boolean isNull() {
    return type() == JsonNodeType.NULL;
  }

  /**
   * @return true if the value exists and is a JSON array node (empty or not) but not JSON {@code
   *     null}
   */
  @TerminalOp(canBeUndefined = true)
  default boolean isArray() {
    return type() == JsonNodeType.ARRAY;
  }

  /**
   * @return true if the value exists and is an JSON object node (empty or not) but not JSON {@code
   *     null}
   */
  @TerminalOp(canBeUndefined = true)
  default boolean isObject() {
    return type() == JsonNodeType.OBJECT;
  }

  /**
   * @return true if the value exists and is an JSON number node (not JSON {@code null})
   * @since 0.10
   */
  @TerminalOp(canBeUndefined = true)
  default boolean isNumber() {
    return type() == JsonNodeType.NUMBER;
  }

  /**
   * @return true if the value exists and is an JSON string node (not JSON {@code null})
   * @since 0.10
   */
  @TerminalOp(canBeUndefined = true)
  default boolean isString() {
    return type() == JsonNodeType.STRING;
  }

  /**
   * @return true if the value exists and is an JSON boolean node (not JSON {@code null})
   * @since 0.10
   */
  @TerminalOp(canBeUndefined = true)
  default boolean isBoolean() {
    return type() == JsonNodeType.BOOLEAN;
  }

  /**
   * @return true if this value exists and is not a JSON array or object
   * @since 1.9
   */
  @TerminalOp(canBeUndefined = true)
  default boolean isSimple() {
    JsonNodeType type = type();
    return type != null && type != JsonNodeType.OBJECT && type != JsonNodeType.ARRAY;
  }

  /**
   * @return true if the value exists and is an JSON number node and has no fraction part or a
   *     fraction of zero
   * @since 0.10
   */
  @TerminalOp(canBeUndefined = true)
  default boolean isInteger() {
    return isNumber() && textValue().isIntegerValue();
  }

  /**
   * @return true, if this node is a string of exactly "NaN" as specified for the special value for
   *     Java doubles
   * @since 1.9
   */
  @TerminalOp(canBeUndefined = true)
  default boolean isNaN() {
    return isString() && textValue().contentEquals("NaN");
  }

  /**
   * @return true, if this node is a string of exactly "Infinity" or "-Infinity" as specified for the
   *     special value for Java doubles
   * @since 1.9
   */
  @TerminalOp(canBeUndefined = true)
  default boolean isInfinity() {
    if (!isString()) return false;
    Text text = textValue();
    return (text.contentEquals("Infinity") || text.contentEquals("-Infinity"));
  }
}
