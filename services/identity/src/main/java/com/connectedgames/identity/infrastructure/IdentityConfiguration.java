package com.connectedgames.identity.infrastructure;

import com.connectedgames.identity.adapters.out.catalog.CatalogVenues;
import com.connectedgames.identity.application.BrowseUsersService;
import com.connectedgames.identity.application.CreateGuestSessionService;
import com.connectedgames.identity.application.CreatePairingCodeService;
import com.connectedgames.identity.application.GetCurrentUserService;
import com.connectedgames.identity.application.ListVenueDevicesService;
import com.connectedgames.identity.application.LoginService;
import com.connectedgames.identity.application.LogoutService;
import com.connectedgames.identity.application.PairDeviceService;
import com.connectedgames.identity.application.RefreshSessionService;
import com.connectedgames.identity.application.RegisterService;
import com.connectedgames.identity.application.ReplaceRolesService;
import com.connectedgames.identity.application.SessionTokens;
import com.connectedgames.identity.application.UnpairDeviceService;
import com.connectedgames.identity.application.port.in.BrowseUsersUseCase;
import com.connectedgames.identity.application.port.in.CreateGuestSessionUseCase;
import com.connectedgames.identity.application.port.in.CreatePairingCodeUseCase;
import com.connectedgames.identity.application.port.in.GetCurrentUserUseCase;
import com.connectedgames.identity.application.port.in.ListVenueDevicesUseCase;
import com.connectedgames.identity.application.port.in.LoginUseCase;
import com.connectedgames.identity.application.port.in.LogoutUseCase;
import com.connectedgames.identity.application.port.in.PairDeviceUseCase;
import com.connectedgames.identity.application.port.in.RefreshSessionUseCase;
import com.connectedgames.identity.application.port.in.RegisterUseCase;
import com.connectedgames.identity.application.port.in.ReplaceRolesUseCase;
import com.connectedgames.identity.application.port.in.UnpairDeviceUseCase;
import com.connectedgames.identity.application.port.out.AccessTokenIssuer;
import com.connectedgames.identity.application.port.out.DeviceRepository;
import com.connectedgames.identity.application.port.out.GuestRepository;
import com.connectedgames.identity.application.port.out.PairingCodeGenerator;
import com.connectedgames.identity.application.port.out.PairingCodeRepository;
import com.connectedgames.identity.application.port.out.PasswordHasher;
import com.connectedgames.identity.application.port.out.RefreshTokenGenerator;
import com.connectedgames.identity.application.port.out.RefreshTokenRepository;
import com.connectedgames.identity.application.port.out.SessionRepository;
import com.connectedgames.identity.application.port.out.UserRepository;
import com.connectedgames.identity.application.port.out.VenueDirectory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;

/**
 * Creates the use cases. The application layer has no Spring, so this is the only place where
 * Spring sees it, and where each use case gets its transaction: all its writes or none.
 */
@Configuration
class IdentityConfiguration {

    private static final Duration CATALOG_TIMEOUT = Duration.ofSeconds(2);

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    SessionTokens sessionTokens(RefreshTokenRepository refreshTokens, RefreshTokenGenerator tokenGenerator,
                                AccessTokenIssuer accessTokens) {
        return new SessionTokens(refreshTokens, tokenGenerator, accessTokens);
    }

    @Bean
    CreateGuestSessionUseCase createGuestSession(GuestRepository guests, SessionRepository sessions,
                                                 SessionTokens tokens, Clock clock, TransactionTemplate transaction) {
        CreateGuestSessionService service = new CreateGuestSessionService(guests, sessions, tokens, clock);
        return nickname -> transaction.execute(status -> service.createGuestSession(nickname));
    }

    @Bean
    LoginUseCase login(UserRepository users, PasswordHasher passwordHasher, SessionRepository sessions,
                       SessionTokens tokens, Clock clock, TransactionTemplate transaction) {
        LoginService service = new LoginService(users, passwordHasher, sessions, tokens, clock);
        return (email, password) -> transaction.execute(status -> service.login(email, password));
    }

    /**
     * No transaction around the refresh: when a used token comes back the session is revoked and
     * then the call fails with 401, and a rollback would undo that revocation. A token used again within
     * a minute, or at the same moment, is a retry and gets new tokens (ADR025).
     */
    @Bean
    RefreshSessionUseCase refreshSession(RefreshTokenRepository refreshTokens, RefreshTokenGenerator tokenGenerator,
                                         SessionRepository sessions, GuestRepository guests, UserRepository users,
                                         DeviceRepository devices, SessionTokens tokens, Clock clock) {
        return new RefreshSessionService(refreshTokens, tokenGenerator, sessions, guests, users, devices, tokens, clock);
    }

    @Bean
    LogoutUseCase logout(SessionRepository sessions, Clock clock, TransactionTemplate transaction) {
        LogoutService service = new LogoutService(sessions, clock);
        return sessionId -> transaction.executeWithoutResult(status -> service.logout(sessionId));
    }

    @Bean
    RegisterUseCase register(UserRepository users, PasswordHasher passwordHasher, SessionRepository sessions,
                             SessionTokens tokens, Clock clock, TransactionTemplate transaction) {
        RegisterService service = new RegisterService(users, passwordHasher, sessions, tokens, clock);
        return (email, password, displayName, guestSession) ->
                transaction.execute(status -> service.register(email, password, displayName, guestSession));
    }

    @Bean
    GetCurrentUserUseCase getCurrentUser(UserRepository users) {
        return new GetCurrentUserService(users);
    }

    @Bean
    BrowseUsersUseCase browseUsers(UserRepository users) {
        return new BrowseUsersService(users);
    }

    @Bean
    VenueDirectory venueDirectory(@Value("${identity.catalog.url}") String catalogUrl) {
        SimpleClientHttpRequestFactory requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(CATALOG_TIMEOUT);
        requests.setReadTimeout(CATALOG_TIMEOUT);
        return new CatalogVenues(RestClient.builder().baseUrl(catalogUrl).requestFactory(requests).build());
    }

    @Bean
    ReplaceRolesUseCase replaceRoles(UserRepository users, VenueDirectory venues, TransactionTemplate transaction) {
        ReplaceRolesService service = new ReplaceRolesService(users, venues);
        return (requester, userId, roles) -> transaction.execute(status -> service.replaceRoles(requester, userId, roles));
    }

    @Bean
    CreatePairingCodeUseCase createPairingCode(UserRepository users, PairingCodeRepository codes,
                                               PairingCodeGenerator generator, Clock clock,
                                               TransactionTemplate transaction) {
        CreatePairingCodeService service = new CreatePairingCodeService(users, codes, generator, clock);
        return (requester, venueId, tableId, surface) ->
                transaction.execute(status -> service.createPairingCode(requester, venueId, tableId, surface));
    }

    @Bean
    PairDeviceUseCase pairDevice(PairingCodeRepository codes, DeviceRepository devices, SessionRepository sessions,
                                 SessionTokens tokens, Clock clock, TransactionTemplate transaction) {
        PairDeviceService service = new PairDeviceService(codes, devices, sessions, tokens, clock);
        return (pairingCode, surface) -> transaction.execute(status -> service.pairDevice(pairingCode, surface));
    }

    @Bean
    ListVenueDevicesUseCase listVenueDevices(DeviceRepository devices) {
        return new ListVenueDevicesService(devices);
    }

    @Bean
    UnpairDeviceUseCase unpairDevice(DeviceRepository devices, SessionRepository sessions, Clock clock,
                                     TransactionTemplate transaction) {
        UnpairDeviceService service = new UnpairDeviceService(devices, sessions, clock);
        return (caller, deviceId) -> transaction.executeWithoutResult(status -> service.unpairDevice(caller, deviceId));
    }
}
