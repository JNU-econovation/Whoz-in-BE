package com.whoz_in.network_api.system.routing_policy;

import com.whoz_in.network_api.common.LinuxCondition;
import com.whoz_in.network_api.common.network_interface.NetworkInterface;
import com.whoz_in.network_api.config.NetworkInterfaceProfile;
import com.whoz_in.network_api.config.NetworkInterfaceProfileConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Conditional;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

@Component
@Conditional(LinuxCondition.class)
public final class MappedRtTables {
    private final List<String> managedNames;
    private final List<String> tables;
    private Map<String, String> rtTables = Map.of();
    private boolean bound;

    public String getByInterfaceName(String interfaceName){
        String table = rtTables.get(interfaceName);
        if (table == null) throw new IllegalStateException(interfaceName + "는 managed인 무선 인터페이스가 아님");
        return table;
    }

    public Map<String, String> get(){
        return this.rtTables;
    }

    public Collection<String> getTables(){
        return tables;
    }

    @Autowired
    public MappedRtTables(NetworkInterfaceProfileConfig profiles) throws IOException {
        this(profiles, Files.readAllLines(Path.of("/etc/iproute2/rt_tables")));
    }

    MappedRtTables(NetworkInterfaceProfileConfig profiles, List<String> lines) {
        managedNames = profiles.getManagedProfiles().stream().map(NetworkInterfaceProfile::interfaceName).toList();
        tables = lines.stream()
                .map(String::trim)                          // 공백 제거
                .filter(line -> !line.isEmpty() && !line.startsWith("#"))  // 빈 줄 및 주석 제거
                .map(line -> line.split("\\s+"))            // 공백 기준 분할
                .filter(parts -> parts.length >= 2)         // 번호와 테이블 이름이 있는 경우만 처리
                .map(parts -> parts[1])                     // 테이블 이름만 추출
                .map(String::trim) // 화이트 스페이스 삭제
                .filter(table-> !List.of("main", "default", "local", "unspec").contains(table)) // 기본 테이블 제외
                .toList();

        if (tables.size() != new HashSet<>(tables).size())
            throw new IllegalStateException("중복 정의된 rt_table이 있습니다.");
    }

    // rt_tables의 순서는 설정된 무선랜 순서에 대응한다. 빠진 장치 때문에 뒤쪽 장치의 테이블을 당겨 쓰면 안 된다.
    public boolean bindIfReady(Map<String, NetworkInterface> interfaces) {
        if (bound) return false;

        List<String> wirelessManagedNIs = managedNames.stream()
                .map(interfaces::get)
                .filter(Objects::nonNull)
                .filter(NetworkInterface::isWireless)
                .map(NetworkInterface::getName)
                .toList();
        if (wirelessManagedNIs.size() < tables.size() && !interfaces.keySet().containsAll(managedNames)) {
            return false;
        }
        if (wirelessManagedNIs.size() != tables.size())
            throw new IllegalStateException("wireless인 managed 인터페이스 개수와(%d) rt_tables의 테이블 개수가(%d) 맞지 않습니다.".formatted(wirelessManagedNIs.size(), tables.size()));

        this.rtTables = IntStream.range(0, tables.size())
                .boxed()
                .collect(Collectors.toUnmodifiableMap(wirelessManagedNIs::get, tables::get));
        bound = true;
        return true;
    }
}
