package net.donila.friend.task;

import java.lang.reflect.Method;
import java.util.function.BooleanSupplier;
import net.donila.friend.McFriend;

/**
 * A public no-argument method of a mod that may be absent. Looked up once, on the first call; without the mod, the
 * class or the method, and after a failed call, the answer is null. Warns once, and only when the mod is there.
 */
final class OptionalMethod {
    private final BooleanSupplier modLoaded;
    private final String className;
    private final String methodName;
    private boolean lookedUp;
    private Method method;

    OptionalMethod(BooleanSupplier modLoaded, String className, String methodName) {
        this.modLoaded = modLoaded;
        this.className = className;
        this.methodName = methodName;
    }

    /** The method's result for this object; null when the object is of another class or the method is unknown. */
    Object call(Object target) {
        if (!this.lookedUp) {
            this.lookedUp = true;
            this.lookUp();
        }

        Method known = this.method;
        if (known == null || !known.getDeclaringClass().isInstance(target)) {
            return null;
        }

        try {
            return known.invoke(target);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            this.method = null;
            McFriend.LOGGER.warn("{}.{} failed and is not used from now on", this.className, this.methodName, error);
            return null;
        }
    }

    private void lookUp() {
        if (!this.modLoaded.getAsBoolean()) {
            return;
        }

        try {
            this.method = Class.forName(this.className).getMethod(this.methodName);
        } catch (ReflectiveOperationException | LinkageError error) {
            McFriend.LOGGER.warn("{}.{} not found, Borya does without it", this.className, this.methodName, error);
        }
    }
}
