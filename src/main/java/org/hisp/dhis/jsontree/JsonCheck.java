package org.hisp.dhis.jsontree;

import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The {@code check}-methods API exists to allow making stronger asserts than the terminal methods
 * would assert by itself. Its API is fluent so that this additional assertions can be made "inline"
 * before calling the terminal operation.
 *
 * <p>For example, numbers, booleans and strings normally provide a duality where a number
 * provided as JSON string can be accessed as number. If this lenient auto-conversion is not
 * preferred a {@code .check(JsonProbe::isNumber)} can be added in to assert the value is given as a
 * JSON number.
 *
 * @author Jan Bernitt
 * @param <T> the self (result) type for chaining
 * @since 1.15
 */
@FunctionalInterface
public interface JsonCheck<T extends JsonProbe> {

  /**
   * @return self
   */
  T asMixed();

  /*
  The utilities...
   */

  default <E extends Exception> T check(Predicate<? super T> is, Supplier<E> orElse) throws E {
    T self = asMixed();
    if (is.test(self)) return self;
    throw orElse.get();
  }

  default <E extends Exception> T check(Predicate<? super T> is, Function<? super T, E> orElse) throws E {
    T self = asMixed();
    if (is.test(self)) return self;
    throw orElse.apply(self);
  }

  default T check(JsonNodeType expected) {
    T self = asMixed();
    if (expected == self.type()) return self;
    // intentionally not using overload to avoid lambda and message string concat cost on success
    throw new IllegalArgumentException(formatCheckError(self, "expected "+expected));
  }

  default T check(JsonNodeType expected, CharSequence message) {
    T self = asMixed();
    // intentionally not using overload to avoid lambda cost on success
    if (expected == self.type()) return self;
    throw new IllegalArgumentException(formatCheckError(self, message));
  }

  default <E extends Exception> T check(JsonNodeType expected, Supplier<E> orElse) throws E {
    T self = asMixed();
    // intentionally not using overload to avoid lambda cost on success
    if (expected == self.type()) return self;
    throw orElse.get();
  }

  default <E extends Exception> T check(JsonNodeType expected, Function<? super T, E> orElse) throws E {
    T self = asMixed();
    // intentionally not using overload to avoid lambda cost on success
    if (expected == self.type()) return self;
    throw orElse.apply(self);
  }

  default T check(Predicate<? super T> is) throws IllegalArgumentException {
    T self = asMixed();
    if (is.test(self)) return self;
    // intentionally not using overload with message to avoid self.toString() cost when valid
    throw new IllegalArgumentException(formatCheckError(self, self.isSimple() ? self.toString() : ""));
  }

  default T check(Predicate<? super T> is, CharSequence message) throws IllegalArgumentException {
    T self = asMixed();
    if (is.test(self)) return self;
    throw new IllegalArgumentException(formatCheckError(self, message));
  }

  private static <T extends JsonProbe> String formatCheckError(T self, CharSequence message) {
    boolean exists = true;
    if (self instanceof JsonValue v) exists = v.exists();
    StringBuilder msg = new StringBuilder();
    if (exists) {
      msg.append("Unexpected ").append(self.type());
    } else {
      msg.append("Missing");
    }
    msg.append(" value at ").append(self.path().toDisplayString());
    if (!message.isEmpty()) {
      msg.append(": ").append(message);
    }
    return msg.toString();
  }
}
