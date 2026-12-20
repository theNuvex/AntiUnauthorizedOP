// AntiUnauthorizedOP - Copyright (C) 2026 theNuvex
// Licensed under the GNU General Public License v3.0 or later, see the LICENSE file.

package io.github.thenuvex.antiunauthorizedop;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;

import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class TestSupport {

    private TestSupport() {
    }

    static Settings settings(String yaml) {
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.loadFromString(yaml);
        } catch (InvalidConfigurationException ex) {
            throw new IllegalStateException(ex);
        }
        return new Settings(config);
    }

    // a Player stand-in that only answers the methods the pure logic calls
    static Player player(String name, UUID uuid, boolean op, Map<String, Boolean> permissions) {
        return player(name, uuid, op, permissions, null);
    }

    static Player player(String name, UUID uuid, boolean op, Map<String, Boolean> permissions, String address) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "getName":
                    return name;
                case "getUniqueId":
                    return uuid;
                case "isOp":
                    return op;
                case "hasPermission":
                    Boolean value = permissions.get(String.valueOf(args[0]));
                    return value != null ? value : op;
                case "getEffectivePermissions":
                    Set<PermissionAttachmentInfo> infos = new HashSet<>();
                    for (Map.Entry<String, Boolean> e : permissions.entrySet()) {
                        infos.add(new PermissionAttachmentInfo((Player) proxy, e.getKey(), null, e.getValue()));
                    }
                    return infos;
                case "getAddress":
                    return address == null ? null : new InetSocketAddress(address, 25565);
                case "hashCode":
                    return System.identityHashCode(proxy);
                case "equals":
                    return proxy == args[0];
                case "toString":
                    return "TestPlayer(" + name + ")";
                default:
                    Class<?> type = method.getReturnType();
                    return type == boolean.class ? (Object) false : type == int.class ? (Object) 0 : null;
            }
        });
    }
}
