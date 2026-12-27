package de.teamlapen.vampirism.gametest.support;

import net.fabricmc.loader.api.FabricLoader;
import java.lang.reflect.Field;

/** Test-only access to the exact vanilla field of a known 1.20.1 class and type. */
public final class FixtureFields {
    private FixtureFields() {}

    public static Field field(Class<?> owner, Class<?> type, String named, String intermediary) {
        String namespace = FabricLoader.getInstance().getMappingResolver().getCurrentRuntimeNamespace();
        String name = switch (namespace) {
            case "named" -> named;
            case "intermediary" -> intermediary;
            default -> throw new IllegalStateException("Unsupported GameTest mapping namespace " + namespace);
        };
        try {
            Field field = owner.getDeclaredField(name);
            if (field.getType() != type) {
                throw new IllegalStateException("Wrong fixture field type: " + field + "; expected " + type);
            }
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new IllegalStateException("Missing/inaccessible GameTest field " + owner.getName() + "." + name
                    + " in " + namespace + " namespace (expected type " + type.getName() + ")", e);
        }
    }

    public static Object get(Object target, Class<?> owner, Class<?> type, String named, String intermediary) {
        try {
            return field(owner, type, named, intermediary).get(target);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Could not read validated fixture field " + named, e);
        }
    }

    public static int getInt(Object target, Class<?> owner, String named, String intermediary) {
        return (Integer) get(target, owner, int.class, named, intermediary);
    }

    public static void setInt(Object target, Class<?> owner, String named, String intermediary, int value) {
        try {
            field(owner, int.class, named, intermediary).setInt(target, value);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Could not set validated fixture field " + named, e);
        }
    }
}
