package com.whoz_in.network_api.system.routing_policy;

import com.whoz_in.network_api.common.network_interface.NetworkAddress;
import com.whoz_in.network_api.common.network_interface.NetworkInterfaceManager;
import com.whoz_in.network_api.common.network_interface.WirelessInfo;
import com.whoz_in.network_api.common.network_interface.WirelessMode;
import com.whoz_in.network_api.config.NetworkInterfaceProfileConfig;
import com.whoz_in.network_api.config.NetworkInterfaceProfileProperties;
import com.whoz_in.network_api.system.validation.NetworkInterfaceValidation;
import com.whoz_in.network_api.system.validation.NetworkInterfaceValidator;
import com.whoz_in.network_api.common.network_interface.NetworkInterfaceStatus;
import com.whoz_in.network_api.common.network_interface.NetworkInterfaceStatusEvent;
import org.springframework.context.PayloadApplicationEvent;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MissingManagedRadioTest {
    private NetworkInterfaceProfileConfig profiles() {
        var properties = new NetworkInterfaceProfileProperties(
                new NetworkInterfaceProfileProperties.Monitor("mon"),
                new NetworkInterfaceProfileProperties.Managed(List.of(
                        new NetworkInterfaceProfileProperties.Mdns("JNU", "first"),
                        new NetworkInterfaceProfileProperties.Mdns("eduroam", "second")),
                        List.of(new NetworkInterfaceProfileProperties.Arp("ECONO_5G", "wired"))));
        return new NetworkInterfaceProfileConfig(properties, "monitor", "mdns", "arp");
    }

    @Test
    void restoringTheFirstRadioAlsoConfiguresTheAlreadyConnectedSecondRadio() {
        var profiles = profiles();
        var tables = new MappedRtTables(profiles, List.of("300 first_table", "400 second_table"));
        var monitor = new WirelessInfo(WirelessMode.MONITOR, null);
        var managed = new WirelessInfo(WirelessMode.MANAGED, null);
        var second = new NetworkAddress("10.0.0.2", "10.0.0.1");
        var radios = new AtomicReference<>(Map.of("mon", monitor, "second", managed));
        var addresses = new AtomicReference<>(Map.of("second", second));
        var routes = mock(IpRouteManager.class);
        var rules = mock(IpRuleManager.class);
        try (var context = new AnnotationConfigApplicationContext()) {
            var manager = new NetworkInterfaceManager(profiles, context, addresses::get, radios::get);
            var routing = new PolicyRoutingInitializer(manager, routes, rules, tables);
            context.getBeanFactory().registerSingleton("routing", routing);
            var events = new ArrayList<NetworkInterfaceStatusEvent>();
            context.addApplicationListener(event -> {
                if (event instanceof PayloadApplicationEvent<?> payload
                        && payload.getPayload() instanceof NetworkInterfaceStatusEvent status) {
                    events.add(status);
                }
            });
            context.refresh();

            assertFalse(new NetworkInterfaceValidator(profiles, manager)
                    .validateObject(new NetworkInterfaceValidation()).hasErrors());
            routing.initialize();
            manager.reportDisconnectedOnStartup();
            assertEquals(List.of("first"), events.stream()
                    .filter(event -> event.status() == NetworkInterfaceStatus.REMOVED)
                    .map(NetworkInterfaceStatusEvent::interfaceName).filter("first"::equals).toList());
            assertTrue(tables.get().isEmpty());
            verifyNoInteractions(routes, rules);

            radios.set(Map.of("mon", monitor, "first", managed, "second", managed));
            manager.refresh();
            assertEquals(Map.of("first", "first_table", "second", "second_table"), tables.get());
            verify(routes).addRoute(second.gateway(), "second", "second_table");
            verify(rules).addRule(second.ip(), "second_table");
            verify(routes, never()).addRoute(anyString(), eq("first"), anyString());

            var first = new NetworkAddress("10.1.0.2", "10.1.0.1");
            addresses.set(Map.of("first", first, "second", second));
            manager.refresh();
            verify(routes).addRoute(first.gateway(), "first", "first_table");
            verify(rules).addRule(first.ip(), "first_table");
        }
    }

    @Test
    void radiosReturningTogetherConfigureEachRouteOnceWhileEthernetIsOffline() {
        var monitor = new WirelessInfo(WirelessMode.MONITOR, null);
        var managed = new WirelessInfo(WirelessMode.MANAGED, null);
        var radios = new AtomicReference<>(Map.of("mon", monitor));
        var addresses = new AtomicReference<>(Map.<String, NetworkAddress>of());
        var routes = mock(IpRouteManager.class);
        var rules = mock(IpRuleManager.class);
        var profiles = profiles();
        var tables = new MappedRtTables(profiles, List.of("300 first_table", "400 second_table"));
        try (var context = new AnnotationConfigApplicationContext()) {
            var manager = new NetworkInterfaceManager(profiles, context, addresses::get, radios::get);
            var routing = new PolicyRoutingInitializer(manager, routes, rules, tables);
            context.getBeanFactory().registerSingleton("routing", routing);
            context.refresh();
            routing.initialize();

            var first = new NetworkAddress("10.1.0.2", "10.1.0.1");
            var second = new NetworkAddress("10.0.0.2", "10.0.0.1");
            radios.set(Map.of("mon", monitor, "first", managed, "second", managed));
            addresses.set(Map.of("first", first, "second", second));
            manager.refresh();
            verify(routes).addRoute(first.gateway(), "first", "first_table");
            verify(routes).addRoute(second.gateway(), "second", "second_table");
            verify(rules).addRule(first.ip(), "first_table");
            verify(rules).addRule(second.ip(), "second_table");
        }
    }
}
