package com.connectedgames.catalog.adapters.in.web;

import com.connectedgames.catalog.application.ConflictException;
import com.connectedgames.catalog.application.ForbiddenException;
import com.connectedgames.catalog.application.InvalidRequestException;
import com.connectedgames.catalog.application.NotFoundException;
import com.connectedgames.catalog.application.port.in.Caller;
import com.connectedgames.catalog.application.port.in.ManageOrganizationsUseCase;
import com.connectedgames.catalog.application.port.in.ManageVenuesUseCase;
import com.connectedgames.catalog.application.port.in.NewOrganization;
import com.connectedgames.catalog.application.port.in.NewVenue;
import com.connectedgames.catalog.application.port.in.VenueChanges;
import com.connectedgames.catalog.domain.OrganizationId;
import com.connectedgames.catalog.domain.organization.Organization;
import com.connectedgames.catalog.domain.venue.Venue;
import com.connectedgames.catalog.domain.venue.VenueId;
import com.connectedgames.catalog.domain.venue.VenueType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@WebMvcTest(ManagePlacesController.class)
@Import(SecurityConfiguration.class)
class ManagePlacesControllerTest {

    private static final OpenApiContract CONTRACT = OpenApiContract.load();
    private static final String ORGANIZATIONS = "/organizations";
    private static final String ORGANIZATION = "/organizations/{organizationId}";
    private static final String VENUES = "/venues";
    private static final String VENUE = "/venues/{venueId}";
    private static final OrganizationId GROUP_ID = new OrganizationId(UUID.randomUUID());
    private static final Organization GROUP = new Organization(GROUP_ID, "Gruppo Belvedere");
    private static final VenueId BELVEDERE_ID = new VenueId(UUID.randomUUID());
    private static final Venue BELVEDERE = new Venue(BELVEDERE_ID, GROUP_ID, "Bar Belvedere", "Via del Belvedere 12",
            "Roma", VenueType.PUBLIC);
    private static final String NEW_VENUE = """
            {"organizationId":"%s","name":"Bar Belvedere","address":"Via del Belvedere 12","city":"Roma","type":"PUBLIC"}"""
            .formatted(GROUP_ID.value());

    @Autowired MockMvc mvc;
    @MockitoBean ManageOrganizationsUseCase manageOrganizations;
    @MockitoBean ManageVenuesUseCase manageVenues;

    private static RequestPostProcessor platformAdmin() {
        return jwt().jwt(token -> token.claim("kind", "USER").claim("roles", List.of(Map.of("role", "PLATFORM_ADMIN"))));
    }

    private MockHttpServletResponse send(MockHttpServletRequestBuilder request, RequestPostProcessor token)
            throws Exception {
        if (token != null) {
            request.with(token);
        }
        return mvc.perform(request).andReturn().getResponse();
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static void followsTheContract(String method, String path, MockHttpServletResponse response)
            throws Exception {
        assertThat(CONTRACT.validateResponse(method, path, response.getStatus(), response.getContentAsString()))
                .isEmpty();
    }

    @Test
    void thePlatformAdminCreatesAndRenamesAnOrganization() throws Exception {
        when(manageOrganizations.create(any(), eq(new NewOrganization("Gruppo Belvedere")))).thenReturn(GROUP);
        when(manageOrganizations.rename(any(), eq(GROUP_ID), eq("Gruppo Belvedere"))).thenReturn(GROUP);

        MockHttpServletResponse created = send(json(post(ORGANIZATIONS), "{\"name\":\"Gruppo Belvedere\"}"), platformAdmin());
        MockHttpServletResponse renamed = send(json(patch(ORGANIZATION, GROUP_ID.value()),
                "{\"name\":\"Gruppo Belvedere\"}"), platformAdmin());

        assertThat(created.getStatus()).isEqualTo(201);
        assertThat(renamed.getStatus()).isEqualTo(200);
        followsTheContract("post", ORGANIZATIONS, created);
        followsTheContract("patch", ORGANIZATION, renamed);
        ArgumentCaptor<Caller> caller = ArgumentCaptor.forClass(Caller.class);
        verify(manageOrganizations).create(caller.capture(), any());
        assertThat(caller.getValue().platformAdmin()).isTrue();
    }

    @Test
    void thePlatformAdminCreatesChangesAndDeletesAVenue() throws Exception {
        NewVenue expected = new NewVenue(GROUP_ID, "Bar Belvedere", "Via del Belvedere 12", "Roma", VenueType.PUBLIC);
        VenueChanges changes = new VenueChanges(Optional.empty(), Optional.empty(), Optional.of("Roma"),
                Optional.of(VenueType.PRIVATE));
        when(manageVenues.create(any(), eq(expected))).thenReturn(BELVEDERE);
        when(manageVenues.update(any(), eq(BELVEDERE_ID), eq(changes))).thenReturn(BELVEDERE);

        MockHttpServletResponse created = send(json(post(VENUES), NEW_VENUE), platformAdmin());
        MockHttpServletResponse changed = send(json(patch(VENUE, BELVEDERE_ID.value()),
                "{\"city\":\"Roma\",\"type\":\"PRIVATE\"}"), platformAdmin());
        MockHttpServletResponse deleted = send(delete(VENUE, BELVEDERE_ID.value()), platformAdmin());

        assertThat(created.getStatus()).isEqualTo(201);
        assertThat(changed.getStatus()).isEqualTo(200);
        assertThat(deleted.getStatus()).isEqualTo(204);
        followsTheContract("post", VENUES, created);
        followsTheContract("patch", VENUE, changed);
        verify(manageVenues).delete(any(), eq(BELVEDERE_ID));
    }

    @Test
    void withoutATokenNothingIsWritten() throws Exception {
        assertThat(send(json(post(ORGANIZATIONS), "{\"name\":\"X\"}"), null).getStatus()).isEqualTo(401);
        assertThat(send(json(post(VENUES), NEW_VENUE), null).getStatus()).isEqualTo(401);
        assertThat(send(delete(VENUE, BELVEDERE_ID.value()), null).getStatus()).isEqualTo(401);
        verifyNoInteractions(manageOrganizations, manageVenues);
    }

    static Stream<Arguments> refusals() {
        return Stream.of(
                Arguments.of(new ForbiddenException("Only a platform admin can do this"), 403),
                Arguments.of(new NotFoundException("Venue does not exist"), 404),
                Arguments.of(new ConflictException("The venue still has tables"), 409),
                Arguments.of(new InvalidRequestException("Organization does not exist"), 400));
    }

    @ParameterizedTest
    @MethodSource("refusals")
    void refusalsAreProblemsOfTheContract(RuntimeException refusal, int status) throws Exception {
        when(manageOrganizations.create(any(), any())).thenThrow(refusal);
        when(manageOrganizations.rename(any(), any(), any())).thenThrow(refusal);
        when(manageVenues.create(any(), any())).thenThrow(refusal);
        when(manageVenues.update(any(), any(), any())).thenThrow(refusal);
        doThrow(refusal).when(manageVenues).delete(any(), any());

        expectRefusal("post", ORGANIZATIONS, send(json(post(ORGANIZATIONS), "{\"name\":\"X\"}"), platformAdmin()), status);
        expectRefusal("patch", ORGANIZATION, send(json(patch(ORGANIZATION, GROUP_ID.value()), "{\"name\":\"X\"}"),
                platformAdmin()), status);
        expectRefusal("post", VENUES, send(json(post(VENUES), NEW_VENUE), platformAdmin()), status);
        expectRefusal("patch", VENUE, send(json(patch(VENUE, BELVEDERE_ID.value()), "{\"city\":\"Roma\"}"),
                platformAdmin()), status);
        expectRefusal("delete", VENUE, send(delete(VENUE, BELVEDERE_ID.value()), platformAdmin()), status);
    }

    private static void expectRefusal(String method, String path, MockHttpServletResponse response, int status)
            throws Exception {
        if (!CONTRACT.declares(method, path, status)) {
            return;
        }
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        followsTheContract(method, path, response);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "[]", "{\"organizationId\":\"x\"}", "{\"city\":null}", "{\"city\":5}",
            "{\"type\":\"SECRET\"}", "{\"color\":\"red\"}"})
    void aVenueChangeThatIsNotValidNeverReachesTheUseCase(String body) throws Exception {
        MockHttpServletResponse response = send(json(patch(VENUE, BELVEDERE_ID.value()), body), platformAdmin());

        assertThat(response.getStatus()).isEqualTo(400);
        followsTheContract("patch", VENUE, response);
        verifyNoInteractions(manageVenues);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"name\":\"Bar\",\"address\":\"Via Roma 1\",\"city\":\"Roma\",\"type\":\"PUBLIC\"}",
            "{\"organizationId\":\"not-a-uuid\",\"name\":\"Bar\",\"address\":\"Via Roma 1\",\"city\":\"Roma\",\"type\":\"PUBLIC\"}",
            "{\"organizationId\":\"00000000-0000-4000-8000-000000000001\",\"name\":\"Bar\",\"city\":\"Roma\",\"type\":\"PUBLIC\"}",
            "{\"organizationId\":\"00000000-0000-4000-8000-000000000001\",\"name\":\"Bar\",\"address\":\"Via Roma 1\",\"city\":\"Roma\",\"type\":0}"})
    void aNewVenueThatIsNotValidNeverReachesTheUseCase(String body) throws Exception {
        MockHttpServletResponse response = send(json(post(VENUES), body), platformAdmin());

        assertThat(response.getStatus()).isEqualTo(400);
        followsTheContract("post", VENUES, response);
        verifyNoInteractions(manageVenues);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"name\":3}", "{\"name\":\"X\",\"id\":\"y\"}"})
    void anOrganizationNameThatIsNotValidNeverReachesTheUseCase(String body) throws Exception {
        MockHttpServletResponse renamed = send(json(patch(ORGANIZATION, GROUP_ID.value()), body), platformAdmin());
        MockHttpServletResponse created = send(json(post(ORGANIZATIONS), body), platformAdmin());

        assertThat(renamed.getStatus()).isEqualTo(400);
        assertThat(created.getStatus()).isEqualTo(400);
        followsTheContract("patch", ORGANIZATION, renamed);
        followsTheContract("post", ORGANIZATIONS, created);
        verifyNoInteractions(manageOrganizations);
    }
}
