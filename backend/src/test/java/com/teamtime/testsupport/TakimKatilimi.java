package com.teamtime.testsupport;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.entity.TeamRole;
import com.teamtime.entity.User;
import com.teamtime.security.JwtService;

/**
 * Kullanıcıyı gerçek akışla takıma katar: yetkili davet eder, kullanıcı kabul eder.
 * ADMIN istenirse takım sahibi kabulden sonra yükseltir (davet her zaman MEMBER üyelik açar).
 */
public final class TakimKatilimi {

    private static final ObjectMapper JSON = new ObjectMapper();

    private TakimKatilimi() {
    }

    public static void katil(MockMvc mockMvc, JwtService jwtService, User davetEden, Long takimId, User davetli,
            TeamRole rol) throws Exception {
        String davetEdenKimligi = "Bearer " + jwtService.generateToken(davetEden);
        String davetliKimligi = "Bearer " + jwtService.generateToken(davetli);
        mockMvc.perform(post("/api/team-invitations/team/{teamId}", takimId)
                        .header(HttpHeaders.AUTHORIZATION, davetEdenKimligi)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(Map.of("invitedUserId", davetli.getId()))))
                .andExpect(status().isOk());

        JsonNode davetler = JSON.readTree(mockMvc.perform(get("/api/team-invitations")
                        .header(HttpHeaders.AUTHORIZATION, davetliKimligi))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        long davetId = -1;
        for (JsonNode davet : davetler) {
            if (davet.path("teamId").asLong() == takimId) {
                davetId = davet.path("invitationId").asLong();
            }
        }
        mockMvc.perform(post("/api/team-invitations/{id}/accept", davetId)
                        .header(HttpHeaders.AUTHORIZATION, davetliKimligi))
                .andExpect(status().isOk());

        if (rol == TeamRole.ADMIN) {
            mockMvc.perform(put("/api/teams/{teamId}/members/{userId}/admin", takimId, davetli.getId())
                            .header(HttpHeaders.AUTHORIZATION, davetEdenKimligi))
                    .andExpect(status().isOk());
        }
    }
}
