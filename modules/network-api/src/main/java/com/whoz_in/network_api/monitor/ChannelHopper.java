package com.whoz_in.network_api.monitor;

import com.whoz_in.network_api.common.LinuxCondition;
import com.whoz_in.network_api.common.process.TransientProcess;
import com.whoz_in.network_api.config.NetworkInterfaceProfileConfig;
import org.springframework.context.annotation.Conditional;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Conditional(LinuxCondition.class)
@Component
public final class ChannelHopper {
    private static final Pattern SCANNED_FREQUENCY = Pattern.compile("(\\d+) MHz");
    private static final Pattern WIPHY = Pattern.compile("wiphy (\\d+)");
    private static final Pattern SUPPORTED_FREQUENCY = Pattern.compile("\\* (\\d+) MHz \\[\\d+\\].*");

    private final String monitorName;
    private final Deque<String> frequencies = new ArrayDeque<>();

    public ChannelHopper(NetworkInterfaceProfileConfig config) {
        monitorName = config.getMonitorProfile().interfaceName();
    }

    @Scheduled(initialDelay = 5000, fixedDelay = 1000)
    public void hop() {
        if (frequencies.isEmpty()) {
            frequencies.addAll(loadFrequencies());
        }
        String frequency = frequencies.poll();
        if (frequency != null) {
            TransientProcess.create("sudo -S iw dev %s set freq %s".formatted(monitorName, frequency))
                    .waitForTermination();
        }
    }

    private List<String> loadFrequencies() {
        List<String> scanned = values("nmcli -t -f FREQ dev wifi", SCANNED_FREQUENCY);
        if (!scanned.isEmpty()) return scanned;

        // 등록용 무선랜이 없으면 NetworkManager가 주변 AP를 스캔할 수 없다.
        return values("iw dev %s info".formatted(monitorName), WIPHY).stream()
                .findFirst()
                .map(phy -> values("iw phy phy%s info".formatted(phy), SUPPORTED_FREQUENCY))
                .orElseGet(List::of);
    }

    private static List<String> values(String command, Pattern pattern) {
        return TransientProcess.create(command).results().stream()
                .map(String::trim)
                .filter(line -> !line.contains("(disabled)"))
                .map(pattern::matcher)
                .filter(Matcher::matches)
                .map(match -> match.group(1))
                .distinct()
                .toList();
    }
}
