package com.whoz_in.main_api.command.api.member.application;

import com.whoz_in.domain.member.MemberRepository;
import com.whoz_in.domain.member.exception.NoMemberException;
import com.whoz_in.domain.member.exception.NoPositionException;
import com.whoz_in.domain.member.model.Position;
import com.whoz_in.main_api.command.shared.application.CommandHandler;
import com.whoz_in.main_api.shared.application.Handler;
import com.whoz_in.main_api.shared.utils.RequesterInfo;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;

@Handler
@RequiredArgsConstructor
public class ChangeMyPositionHandler implements CommandHandler<ChangeMyPosition, Void> {
    private static final Set<Position> SELECTABLE = Set.of(
            Position.FE, Position.BE, Position.APP, Position.GAME, Position.PM, Position.DE);

    private final RequesterInfo requesterInfo;
    private final MemberRepository members;

    @Override
    @Transactional
    public Void handle(ChangeMyPosition command) {
        Position position = Position.findByName(command.position());
        if (!SELECTABLE.contains(position)) {
            throw NoPositionException.EXCEPTION;
        }
        if (!members.updatePosition(requesterInfo.getMemberId(), position)) {
            throw NoMemberException.EXCEPTION;
        }
        return null;
    }
}
