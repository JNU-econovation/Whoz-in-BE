package com.whoz_in.network_api.monitor;

import com.whoz_in.network_api.common.process.TransientProcess;
import com.whoz_in.network_api.config.NetworkInterfaceProfile;
import com.whoz_in.network_api.config.NetworkInterfaceProfileConfig;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;

import static org.mockito.Mockito.*;

class ChannelHopperTest {
    @Test
    void scansSupportedFrequenciesWhenManagedRadiosAreAbsent() {
        var config = mock(NetworkInterfaceProfileConfig.class);
        when(config.getMonitorProfile()).thenReturn(new NetworkInterfaceProfile("mon", "monitor", null));
        var hopper = new ChannelHopper(config);
        try (var processes = mockStatic(TransientProcess.class)) {
            output(processes, "nmcli -t -f FREQ dev wifi");
            output(processes, "iw dev mon info", "Interface mon", "  wiphy 3");
            output(processes, "iw phy phy3 info", "  * 2412 MHz [1] (20.0 dBm)",
                    "  * 2462 MHz [11] (disabled)", "  * 5765 MHz [153] (20.0 dBm) (no IR)");
            output(processes, "sudo -S iw dev mon set freq 2412");
            output(processes, "sudo -S iw dev mon set freq 5765");
            hopper.hop();
            hopper.hop();
            processes.verify(() -> TransientProcess.create("sudo -S iw dev mon set freq 2412"));
            processes.verify(() -> TransientProcess.create("sudo -S iw dev mon set freq 5765"));
            processes.verify(() -> TransientProcess.create("sudo -S iw dev mon set freq 2462"), never());

            output(processes, "nmcli -t -f FREQ dev wifi", "2462 MHz");
            output(processes, "sudo -S iw dev mon set freq 2462");
            hopper.hop();
            processes.verify(() -> TransientProcess.create("sudo -S iw dev mon set freq 2462"));
            processes.verify(() -> TransientProcess.create("iw phy phy3 info"), times(1));
        }
    }

    private void output(MockedStatic<TransientProcess> processes, String command, String... lines) {
        var process = mock(TransientProcess.class);
        when(process.results()).thenReturn(List.of(lines));
        processes.when(() -> TransientProcess.create(command)).thenReturn(process);
    }
}
