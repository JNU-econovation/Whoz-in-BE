package com.whoz_in.network_api.controller;

import com.whoz_in.network_api.common.network_interface.NetworkInterface;
import com.whoz_in.network_api.common.network_interface.NetworkInterfaceManager;
import com.whoz_in.network_api.common.util.IpHolder;
import com.whoz_in.network_api.config.NetworkInterfaceProfile;
import com.whoz_in.network_api.config.NetworkInterfaceProfileConfig;
import com.whoz_in.network_api.controller.docs.MyIpApi;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1")
public class MyIpController implements MyIpApi {
    private final NetworkInterfaceProfileConfig profileConfig;
    private final NetworkInterfaceManager manager;
    private final IpHolder ipHolder;
    private final List<String> hosts;

    public MyIpController(
            IpHolder ipHolder,
            NetworkInterfaceProfileConfig profileConfig,
            NetworkInterfaceManager manager,
            @Value("${my-ip-hosts}") List<String> hosts
            ) {
        this.profileConfig = profileConfig;
        this.manager = manager;
        this.ipHolder = ipHolder;
        this.hosts = hosts;
    }

    @Override
    @GetMapping("/my-ip")
    public ResponseEntity<String> getIp() throws UnknownHostException {
        Map<String, NetworkInterface> interfaces = manager.get();
        String ip = ipHolder.getIp();
        boolean fromGateway = false;
        for (NetworkInterfaceProfile profile : profileConfig.getManagedProfiles()) {
            NetworkInterface ni = interfaces.get(profile.interfaceName());
            if (ni == null || !ni.isConnected()) {
                return ResponseEntity.internalServerError().body("동아리방 서버의 와이파이가 불안정합니다.");
            }
            if (ni.getNetworkAddress().gateway().equals(ip)) fromGateway = true;
        }
        log.info("Requester Info : " + ip);
        if (fromGateway || !InetAddress.getByName(ip).isSiteLocalAddress()){ // 루프백도 외부 아이피로 간주된다.
            return ResponseEntity.badRequest().body("외부 아이피로 요청됨");
        }
        return ResponseEntity.ok(ip);
    }

    @Override
    @GetMapping("/my-ip-hosts")
    public ResponseEntity<List<String>> getAccessIps(){
        return ResponseEntity.ok(this.hosts);
    }
}
