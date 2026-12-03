package com.whoz_in.network_api.system.validation;

import com.whoz_in.network_api.common.LinuxCondition;
import com.whoz_in.network_api.common.network_interface.NetworkInterface;
import com.whoz_in.network_api.common.network_interface.NetworkInterfaceManager;
import com.whoz_in.network_api.common.validation.CustomValidator;
import com.whoz_in.network_api.config.NetworkInterfaceProfileConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Conditional;
import org.springframework.stereotype.Component;
import org.springframework.validation.Errors;

import java.util.Map;

@Component
@Slf4j
@Conditional(LinuxCondition.class)
@RequiredArgsConstructor
public class NetworkInterfaceValidator extends CustomValidator<NetworkInterfaceValidation> {
    private final NetworkInterfaceProfileConfig config;
    private final NetworkInterfaceManager manager;

    @Override
    public void validate(NetworkInterfaceValidation target, Errors errors) {
        Map<String, NetworkInterface> systemNiMap = manager.get();
        String monitorName = config.getMonitorProfile().interfaceName();
        if (!systemNiMap.containsKey(monitorName)) {
            errors.reject("networkInterface.notExists", new Object[]{monitorName},
                    "%s 네트워크 인터페이스가 존재하지 않습니다.".formatted(monitorName));
        }
        config.getManagedProfiles().forEach(profile -> {
            NetworkInterface ni = systemNiMap.get(profile.interfaceName());
            if (ni == null || !ni.isConnected()) {
                log.warn("기기 등록용 인터페이스 {}를 사용할 수 없습니다. 재실 수집을 계속합니다.", profile.interfaceName());
            }
        });
    }
}
