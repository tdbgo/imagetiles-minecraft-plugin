package kr.playcity.imagetiles.compat;

import com.bergerkiller.bukkit.common.Common;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.entity.Player;

public final class BukkitCompatibility {
    private final Method bukkitGetMap;
    private final Method playerGetLocale;
    private final Method serverGetMinecraftVersion;

    public BukkitCompatibility() {
        Method intMap = optionalMethod(Bukkit.class, "getMap", Integer.TYPE);
        this.bukkitGetMap = intMap != null ? intMap : requiredMethod(Bukkit.class, "getMap", Short.TYPE);
        this.playerGetLocale = optionalMethod(Player.class, "getLocale");
        this.serverGetMinecraftVersion = optionalMethod(Server.class, "getMinecraftVersion");
    }

    /** Read-only collision check. This method never allocates a Bukkit map. */
    public boolean hasPhysicalMap(int id) {
        Class<?> parameter = bukkitGetMap.getParameterTypes()[0];
        Object argument;
        if (parameter == Short.TYPE) {
            if (id < Short.MIN_VALUE || id > Short.MAX_VALUE) {
                return false;
            }
            argument = Short.valueOf((short) id);
        } else {
            argument = Integer.valueOf(id);
        }
        return invoke(bukkitGetMap, null, argument) != null;
    }

    public boolean usesLegacyMapIds() {
        return bukkitGetMap.getParameterTypes()[0] == Short.TYPE;
    }

    public boolean supportsHorizontalItemFrames() {
        return Common.evaluateMCVersion(">=", "1.13");
    }

    public String getPlayerLocale(Player player) {
        if (playerGetLocale == null) {
            return null;
        }
        Object locale = invoke(playerGetLocale, player);
        return locale instanceof String ? (String) locale : null;
    }

    public String getMinecraftVersion() {
        if (serverGetMinecraftVersion != null) {
            Object value = invoke(serverGetMinecraftVersion, Bukkit.getServer());
            if (value instanceof String && !((String) value).trim().isEmpty()) {
                return ((String) value).trim();
            }
        }
        String bukkitVersion = Bukkit.getBukkitVersion();
        int separator = bukkitVersion.indexOf('-');
        return separator < 0 ? bukkitVersion : bukkitVersion.substring(0, separator);
    }

    public String getPaletteKey() {
        return "minecraft-" + getMinecraftVersion();
    }

    public List<String> describe() {
        List<String> details = new ArrayList<String>();
        details.add("minecraft=" + getMinecraftVersion());
        details.add("map-id=" + bukkitGetMap.getParameterTypes()[0].getSimpleName());
        details.add("map-storage=virtual-only");
        details.add("locale=" + (playerGetLocale != null));
        return Collections.unmodifiableList(details);
    }

    private static Method requiredMethod(Class<?> owner, String name, Class<?>... parameters) {
        Method method = optionalMethod(owner, name, parameters);
        if (method == null) {
            throw new IllegalStateException("Required API method is missing: " + owner.getName() + '#' + name);
        }
        return method;
    }

    private static Method optionalMethod(Class<?> owner, String name, Class<?>... parameters) {
        try {
            return owner.getMethod(name, parameters);
        } catch (NoSuchMethodException exception) {
            return null;
        }
    }

    private static Object invoke(Method method, Object target, Object... arguments) {
        try {
            return method.invoke(target, arguments);
        } catch (IllegalAccessException exception) {
            throw new IllegalStateException("Cannot access compatibility method " + method, exception);
        } catch (InvocationTargetException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            if (cause instanceof Error) {
                throw (Error) cause;
            }
            throw new IllegalStateException("Compatibility method failed: " + method, cause);
        }
    }
}
