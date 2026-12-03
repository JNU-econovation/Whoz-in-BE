package com.whoz_in.network_api.system.routing_policy;

import com.whoz_in.network_api.common.LinuxCondition;
import com.whoz_in.network_api.common.network_interface.NetworkInterface;
import com.whoz_in.network_api.common.network_interface.NetworkInterfaceManager;
import com.whoz_in.network_api.common.network_interface.NetworkInterfaceStatusEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.Map;

import static com.whoz_in.network_api.common.network_interface.NetworkInterfaceStatus.ADDED;
import static com.whoz_in.network_api.common.network_interface.NetworkInterfaceStatus.ADDED_AND_RECONNECTED;
import static com.whoz_in.network_api.common.network_interface.NetworkInterfaceStatus.ADDRESS_CHANGED;
import static com.whoz_in.network_api.common.network_interface.NetworkInterfaceStatus.RECONNECTED;

@Conditional(LinuxCondition.class)
@Component
@RequiredArgsConstructor
public class PolicyRoutingInitializer {
    private final NetworkInterfaceManager networkInterfaceManager;
    private final IpRouteManager ipRouteManager;
    private final IpRuleManager ipRuleManager;
    private final MappedRtTables mappedRtTables;


    @EventListener
    private void handle(NetworkInterfaceStatusEvent event) {
        if (event.status() == ADDED || event.status() == ADDED_AND_RECONNECTED) {
            if (mappedRtTables.bindIfReady(networkInterfaceManager.get())) {
                configureAllRoutes(networkInterfaceManager.get());
                return;
            }
        }
        if (event.status() == RECONNECTED || event.status() == ADDED_AND_RECONNECTED || event.status() == ADDRESS_CHANGED) {
            configureRoute(event.interfaceName(), event.now());
        }
    }

    public void initialize() {
        Map<String, NetworkInterface> interfaces = networkInterfaceManager.get();
        mappedRtTables.bindIfReady(interfaces);
        configureAllRoutes(interfaces);
    }

    private void configureAllRoutes(Map<String, NetworkInterface> interfaces) {
        mappedRtTables.get().keySet().forEach(name -> configureRoute(name, interfaces.get(name)));
    }

    private void configureRoute(String name, NetworkInterface networkInterface) {
        String table = mappedRtTables.get().get(name);
        if (table == null) return;
        ipRuleManager.deleteByTable(table);
        ipRouteManager.deleteByTable(table);
        if (networkInterface == null || !networkInterface.isConnected()) return;
        ipRuleManager.addRule(networkInterface.getNetworkAddress().ip(), table);
        ipRouteManager.addRoute(networkInterface.getNetworkAddress().gateway(), name, table);
    }
}
