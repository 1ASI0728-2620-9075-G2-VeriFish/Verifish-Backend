package io.github.rafaviv.yakubackend.equipment.domain.model.valueobjects;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Naming rules of an IoT node: every component is registered as {@code <deviceId>-<suffix>}.
 */
public final class DeviceCodes {

    public static final List<String> SUFFIXES = List.of("B1", "B2", "TEMP", "TURB", "PH");

    private static final Pattern COMPONENT = Pattern.compile("^(.+)-(" + String.join("|", SUFFIXES) + ")$");

    private DeviceCodes() {
    }

    public static boolean isComponent(String physicalCode) {
        return physicalCode != null && COMPONENT.matcher(physicalCode).matches();
    }

    /** The node identifier of a physical code. A code without a known suffix identifies itself. */
    public static String deviceIdOf(String physicalCode) {
        var matcher = COMPONENT.matcher(physicalCode);
        return matcher.matches() ? matcher.group(1) : physicalCode;
    }
}
