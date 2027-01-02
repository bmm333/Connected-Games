package com.connectedgames.identity.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import com.connectedgames.identity.application.port.in.ActiveSession;
import com.connectedgames.identity.application.port.in.DeviceSession;
import com.connectedgames.identity.application.port.in.GuestSession;
import com.connectedgames.identity.application.port.in.RefreshSessionUseCase;
import com.connectedgames.identity.application.port.in.UserSession;
import com.connectedgames.identity.application.port.out.DeviceRepository;
import com.connectedgames.identity.application.port.out.GuestRepository;
import com.connectedgames.identity.application.port.out.RefreshTokenGenerator;
import com.connectedgames.identity.application.port.out.RefreshTokenRepository;
import com.connectedgames.identity.application.port.out.SessionRepository;
import com.connectedgames.identity.application.port.out.UserRepository;
import com.connectedgames.identity.domain.PlayerId;
import com.connectedgames.identity.domain.device.Device;
import com.connectedgames.identity.domain.device.DeviceId;
import com.connectedgames.identity.domain.guest.Guest;
import com.connectedgames.identity.domain.session.RefreshToken;
import com.connectedgames.identity.domain.session.Session;
import com.connectedgames.identity.domain.user.User;
import com.connectedgames.identity.domain.user.UserId;

public final class RefreshSessionService implements RefreshSessionUseCase
{
    public static final Duration RETRY_WINDOW = Duration.ofSeconds(60);

    private final RefreshTokenRepository refreshTokens;
    private final RefreshTokenGenerator tokenGenerator;
    private final SessionRepository sessions;
    private final GuestRepository guests;
    private final UserRepository users;
    private final DeviceRepository devices;
    private final SessionTokens tokens;
    private final Clock clock;

    public RefreshSessionService(RefreshTokenRepository refreshTokens,RefreshTokenGenerator tokenGenerator,
            SessionRepository sessions,GuestRepository guests,UserRepository users,DeviceRepository devices,
            SessionTokens tokens,Clock clock)
    {
        this.refreshTokens=refreshTokens;
        this.tokenGenerator=tokenGenerator;
        this.sessions=sessions;
        this.guests=guests;
        this.users=users;
        this.devices=devices;
        this.tokens=tokens;
        this.clock=clock;
    }

    @Override
    public ActiveSession refreshSession(String refreshToken)
    {
        Instant now=clock.instant();

        RefreshToken token=refreshTokens.findByHash(tokenGenerator.hash(refreshToken))
                .orElseThrow(InvalidRefreshTokenException::new);
        Session session=sessions.findById(token.sessionId())
                .orElseThrow(() -> new IllegalStateException("Refresh token references a missing session"));

        // a used token sent again means someone has a copy: end the session for whoever holds it,
        // unless it is the first retry within the window, which takes the place of a lost answer
        if(token.isUsed())
        {
            if(!token.canBeRetried(RETRY_WINDOW, now) || !session.isActive(now)
                    || !refreshTokens.claimRetry(token.tokenHash(), now))
            {
                sessions.save(session.revoked(now));
                throw new InvalidRefreshTokenException();
            }
            if(token.replacedBy()!=null)
            {
                refreshTokens.invalidate(token.replacedBy(), now);
            }
            return renewed(token, session, now);
        }
        if(!session.isActive(now))
        {
            throw new InvalidRefreshTokenException();
        }
        if(!markUsed(token, now) && !refreshTokens.claimRetry(token.tokenHash(), now))
        {
            sessions.save(session.revoked(now));
            throw new InvalidRefreshTokenException();
        }
        return renewed(token, session, now);
    }

    private ActiveSession renewed(RefreshToken token, Session session, Instant now)
    {
        Session refreshed=session.refreshed(now);
        if(!sessions.extend(refreshed.id(), refreshed.refreshExpiresAt(), now))
        {
            throw new InvalidRefreshTokenException();
        }
        ActiveSession renewed=switch(refreshed.kind())
        {
            case GUEST -> guestSession(refreshed,now);
            case USER -> userSession(refreshed,now);
            case DEVICE -> deviceSession(refreshed,now);
        };
        refreshTokens.recordSuccessor(token.tokenHash(), tokenGenerator.hash(renewed.session().refreshToken()));
        return renewed;
    }

    private boolean markUsed(RefreshToken token, Instant now)
    {
        try
        {
            refreshTokens.save(token.used(now));
            return true;
        }
        catch(InvalidRefreshTokenException usedAtTheSameMoment)
        {
            return false;
        }
    }

    private GuestSession guestSession(Session session,Instant now)
    {
        Guest guest=guests.findByPlayerId(new PlayerId(session.subjectId()))
                .orElseThrow(() -> new IllegalStateException("Session " + session.id().value() + " references a missing guest"));
        return new GuestSession(guest,tokens.issue(session,guest.playerId(),SessionTokens.GUEST_ROLES,now));
    }

    // roles are read again on every refresh, so a removed role is gone within one access token lifetime
    private UserSession userSession(Session session,Instant now)
    {
        User user=users.findById(new UserId(session.subjectId()))
                .orElseThrow(() -> new IllegalStateException("Session " + session.id().value() + " references a missing user"));
        return new UserSession(user,tokens.issue(session,user.playerId(),user.roles(),now));
    }

    // a display has no role; its device is loaded again so the tokens always describe the table it is paired with
    private DeviceSession deviceSession(Session session,Instant now)
    {
        DeviceId deviceId=new DeviceId(session.subjectId());
        Device device=devices.findById(deviceId).orElseThrow(InvalidRefreshTokenException::new);
        devices.markSeen(deviceId,now);
        return new DeviceSession(device.seen(now),tokens.issueForDevice(session,device,now));
    }
}
