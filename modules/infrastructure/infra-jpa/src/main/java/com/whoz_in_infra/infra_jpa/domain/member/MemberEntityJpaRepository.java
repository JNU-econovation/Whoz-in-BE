package com.whoz_in_infra.infra_jpa.domain.member;

import com.whoz_in.domain.member.model.Position;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MemberEntityJpaRepository extends JpaRepository<MemberEntity, UUID> {
    @Modifying
    @Query("update MemberEntity m set m.position = :position, m.updatedAt = :now where m.id = :memberId")
    int updatePosition(@Param("memberId") UUID memberId, @Param("position") Position position,
                       @Param("now") LocalDateTime now);

    Optional<MemberEntity> findOneById(UUID memberId);
    List<MemberEntity> findByName(String name);
    boolean existsBySocialId(String socialId);
    Optional<MemberEntity> findBySocialId(String socialId);
}
