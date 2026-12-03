package com.whoz_in.network_api;

import com.whoz_in.network_api.common.network_interface.NetworkAddress;
import com.whoz_in.network_api.common.network_interface.NetworkInterfaceManager;
import com.whoz_in.network_api.common.network_interface.NetworkInterfaceStatusEvent;
import com.whoz_in.network_api.common.network_interface.NetworkInterfaceStatus;
import com.whoz_in.network_api.common.network_interface.WirelessInfo;
import com.whoz_in.network_api.common.network_interface.WirelessMode;
import com.whoz_in.network_api.config.DynamicCorsConfigurationSource;
import com.whoz_in.network_api.config.NetworkApiFrontendUrlProvider;
import com.whoz_in.network_api.config.NetworkInterfaceProfileConfig;
import com.whoz_in.network_api.config.NetworkInterfaceProfileProperties;
import com.whoz_in.network_api.controller.MyIpController;
import com.whoz_in.network_api.system.routing_policy.IpRouteManager;
import com.whoz_in.network_api.system.routing_policy.IpRuleManager;
import com.whoz_in.network_api.system.routing_policy.MappedRtTables;
import com.whoz_in.network_api.system.routing_policy.PolicyRoutingInitializer;
import com.whoz_in.network_api.system.validation.NetworkInterfaceValidation;
import com.whoz_in.network_api.system.validation.NetworkInterfaceValidator;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DisconnectedWifiStartupTest {
    private final NetworkInterfaceProfileConfig profiles = new NetworkInterfaceProfileConfig(
            new NetworkInterfaceProfileProperties(
                    new NetworkInterfaceProfileProperties.Monitor("mon"),
                    new NetworkInterfaceProfileProperties.Managed(
                            List.of(new NetworkInterfaceProfileProperties.Mdns("JNU", "wlan")),
                            List.of(new NetworkInterfaceProfileProperties.Arp("ECONO_5G", "eth")))),
            "monitor", "mdns", "arp");
    private final NetworkAddress ethernet = new NetworkAddress("192.168.0.2", "192.168.0.1");
    private final NetworkAddress wifi = new NetworkAddress("10.0.0.2", "10.0.0.1");
    private final AtomicReference<Map<String, NetworkAddress>> addresses =
            new AtomicReference<>(Map.of("eth", ethernet));
    private final Map<String, WirelessInfo> radios = Map.of(
            "mon", new WirelessInfo(WirelessMode.MONITOR, null),
            "wlan", new WirelessInfo(WirelessMode.MANAGED, null));

    @Test
    void wifiCanDisconnectAndRecoverWithoutRestartingRegistrationOrCors() throws Exception {
        var manager = new NetworkInterfaceManager(profiles, event -> {}, addresses::get, () -> radios);
        var validator = new NetworkInterfaceValidator(profiles, manager);
        assertFalse(validator.validateObject(new NetworkInterfaceValidation()).hasErrors());
        assertFalse(manager.isAvailable(WirelessMode.MANAGED));

        var provider = new NetworkApiFrontendUrlProvider(manager, profiles, "JNU", 3000);
        var cors = new DynamicCorsConfigurationSource(provider);
        var clientIp = new AtomicReference<>("192.168.0.50");
        var myIp = new MyIpController(clientIp::get, profiles, manager, List.of());
        assertEquals(List.of("http://localhost:3000"), cors.getCorsConfiguration(null).getAllowedOrigins());
        assertEquals(500, myIp.getIp().getStatusCode().value());
        assertEquals("http://192.168.0.2:3000",
                new NetworkApiFrontendUrlProvider(manager, profiles, "ECONO_5G", 3000).get().orElseThrow());

        addresses.set(Map.of("eth", ethernet, "wlan", wifi));
        manager.refresh();
        assertTrue(manager.isAvailable(WirelessMode.MANAGED));
        assertEquals("http://10.0.0.2:3000", cors.getCorsConfiguration(null).checkOrigin("http://10.0.0.2:3000"));
        assertEquals(200, myIp.getIp().getStatusCode().value());
        clientIp.set(wifi.gateway());
        assertEquals(400, myIp.getIp().getStatusCode().value());

        addresses.set(Map.of("eth", ethernet));
        manager.refresh();
        assertNull(cors.getCorsConfiguration(null).checkOrigin("http://10.0.0.2:3000"));
        assertEquals(500, myIp.getIp().getStatusCode().value());
    }

    @Test
    void routingWaitsForTheInterfaceToHaveAnAddress() {
        var rules = mock(IpRuleManager.class);
        var routes = mock(IpRouteManager.class);
        var tables = mock(MappedRtTables.class);
        when(tables.get()).thenReturn(Map.of("wlan", "school"));
        try (var context = new AnnotationConfigApplicationContext()) {
            var manager = new NetworkInterfaceManager(profiles, context, addresses::get, () -> radios);
            var routing = new PolicyRoutingInitializer(manager, routes, rules, tables);
            context.getBeanFactory().registerSingleton("routing", routing);
            context.refresh();
            routing.initialize();
            verify(rules, never()).addRule(anyString(), anyString());
            verify(routes, never()).addRoute(anyString(), anyString(), anyString());

            addresses.set(Map.of("eth", ethernet, "wlan", wifi));
            manager.refresh();
            verify(rules).addRule(wifi.ip(), "school");
            verify(routes).addRoute(wifi.gateway(), "wlan", "school");

            var renewed = new NetworkAddress("10.1.0.2", "10.1.0.1");
            addresses.set(Map.of("eth", ethernet, "wlan", renewed));
            manager.refresh();
            verify(rules).addRule(renewed.ip(), "school");
            verify(routes).addRoute(renewed.gateway(), "wlan", "school");
        }
    }

    @Test
    void recoveryListenersReceiveTheInitialOutage() {
        var events = new ArrayList<NetworkInterfaceStatusEvent>();
        var manager = new NetworkInterfaceManager(profiles, event -> events.add((NetworkInterfaceStatusEvent) event),
                addresses::get, () -> radios);
        manager.reportDisconnectedOnStartup();
        manager.refresh();
        assertEquals(1, events.size());
        assertEquals("wlan", events.get(0).interfaceName());
        assertEquals(NetworkInterfaceStatus.DISCONNECTED, events.get(0).status());
    }

    @Test
    void missingMonitorInterfaceStillFailsStartupValidation() {
        var manager = new NetworkInterfaceManager(profiles, event -> {}, addresses::get,
                () -> Map.of("wlan", radios.get("wlan")));
        var validator = new NetworkInterfaceValidator(profiles, manager);
        assertTrue(validator.validateObject(new NetworkInterfaceValidation()).hasErrors());
    }
}
