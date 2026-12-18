package com.teamtime.integration;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamtime.entity.Project;
import com.teamtime.entity.Team;
import com.teamtime.entity.TeamRole;
import com.teamtime.entity.User;
import com.teamtime.repository.ProjectRepository;
import com.teamtime.repository.TaskRepository;
import com.teamtime.repository.TeamMemberRepository;
import com.teamtime.repository.TeamRepository;
import com.teamtime.repository.UserRepository;
import com.teamtime.repository.NotificationRepository;
import com.teamtime.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:project-team-authorization;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "jwt.secret=test-jwt-secret-with-at-least-32-characters",
        "verification.code.secret=test-secret",
        "spring.mail.username=noreply@teamtime.test"
})
class ProjectTeamAuthorizationTests {

    private static final String AUTHORIZATION = "Authorization";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TeamRepository teamRepository;

    @Autowired
    private TeamMemberRepository teamMemberRepository;

    @Autowired
    private ProjectRepository projectRepository;

    @Autowired
    private TaskRepository taskRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    private User owner;
    private User admin;
    private User member;
    private User outsider;

    @BeforeEach
    void setUp() {
        notificationRepository.deleteAll();
        taskRepository.deleteAll();
        projectRepository.deleteAll();
        teamMemberRepository.deleteAll();
        teamRepository.deleteAll();
        userRepository.deleteAll();

        owner = userRepository.save(new User(null, "Owner", "User", "owner-project@example.com", "password"));
        admin = userRepository.save(new User(null, "Admin", "User", "admin-project@example.com", "password"));
        member = userRepository.save(new User(null, "Member", "User", "member-project@example.com", "password"));
        outsider = userRepository.save(new User(null, "Outsider", "User", "outsider-project@example.com", "password"));
    }

    @Test
    void personalProjectCreationStillWorksAndIsPrivate() throws Exception {
        Long personalProjectId = createPersonalProject(owner, "Personal Plan");

        mockMvc.perform(get("/api/projects/{id}", personalProjectId)
                        .header(AUTHORIZATION, bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectName").value("Personal Plan"))
                .andExpect(jsonPath("$.teamId").value(nullValue()))
                .andExpect(jsonPath("$.teamName").value(nullValue()))
                .andExpect(jsonPath("$.teamProject").value(false));

        mockMvc.perform(get("/api/projects/{id}", personalProjectId)
                        .header(AUTHORIZATION, bearer(outsider)))
                .andExpect(status().isNotFound());
    }

    @Test
    void ownerAndAdminCanCreateTeamProjects() throws Exception {
        Long teamId = createTeam(owner, "Delivery Team");
        addMember(owner, teamId, admin.getId(), TeamRole.ADMIN);

        Long ownerProjectId = createTeamProject(owner, teamId, "Owner Team Project");
        Long adminProjectId = createTeamProject(admin, teamId, "Admin Team Project");

        mockMvc.perform(get("/api/projects/{id}", ownerProjectId)
                        .header(AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teamId").value(teamId))
                .andExpect(jsonPath("$.teamName").value("Delivery Team"))
                .andExpect(jsonPath("$.teamProject").value(true));

        mockMvc.perform(get("/api/projects/{id}", adminProjectId)
                        .header(AUTHORIZATION, bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teamId").value(teamId));
    }

    @Test
    void teamNameIsDerivedFromCurrentTeamName() throws Exception {
        Long teamId = createTeam(owner, "Original Team Name");
        Long projectId = createTeamProject(owner, teamId, "Derived Team Name Project");

        Team team = teamRepository.findById(teamId).orElseThrow();
        team.setName("Renamed Team");
        teamRepository.save(team);

        mockMvc.perform(get("/api/projects/{id}", projectId)
                        .header(AUTHORIZATION, bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teamId").value(teamId))
                .andExpect(jsonPath("$.teamName").value("Renamed Team"));
    }

    @Test
    void legacyRequestTeamNameIsIgnored() throws Exception {
        mockMvc.perform(post("/api/projects")
                        .header(AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "projectName": "Legacy Team Name Input",
                                  "description": "Legacy text must not create a team link",
                                  "teamName": "Do Not Store"
                                }
                                """))
                .andExpect(status().isOk());

        Project project = latestAccessibleProject(owner);

        mockMvc.perform(get("/api/projects/{id}", project.getId())
                        .header(AUTHORIZATION, bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teamId").value(nullValue()))
                .andExpect(jsonPath("$.teamName").value(nullValue()))
                .andExpect(jsonPath("$.teamProject").value(false));
    }

    @Test
    void memberCannotCreateTeamProjectAndNonMemberCannot() throws Exception {
        Long teamId = createTeam(owner, "Restricted Team");
        addMember(owner, teamId, member.getId(), TeamRole.MEMBER);

        mockMvc.perform(post("/api/projects")
                        .header(AUTHORIZATION, bearer(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(teamProjectJson(teamId, "Member Attempt")))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/projects")
                        .header(AUTHORIZATION, bearer(outsider))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(teamProjectJson(teamId, "Outsider Attempt")))
                .andExpect(status().isForbidden());
    }

    @Test
    void teamMemberCanViewButCannotUpdateOrDeleteTeamProject() throws Exception {
        Long teamId = createTeam(owner, "Viewer Team");
        addMember(owner, teamId, member.getId(), TeamRole.MEMBER);
        Long projectId = createTeamProject(owner, teamId, "Shared Project");

        mockMvc.perform(get("/api/projects/{id}", projectId)
                        .header(AUTHORIZATION, bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectName").value("Shared Project"));

        mockMvc.perform(put("/api/projects/{id}", projectId)
                        .header(AUTHORIZATION, bearer(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "projectName": "Blocked"
                                }
                                """))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/projects/{id}", projectId)
                        .header(AUTHORIZATION, bearer(member)))
                .andExpect(status().isForbidden());
    }

    @Test
    void ownerAndAdminCanUpdateAndDeleteTeamProject() throws Exception {
        Long teamId = createTeam(owner, "Manager Team");
        addMember(owner, teamId, admin.getId(), TeamRole.ADMIN);
        Long projectForAdmin = createTeamProject(owner, teamId, "Admin Editable");
        Long projectForOwner = createTeamProject(admin, teamId, "Owner Deletable");

        mockMvc.perform(put("/api/projects/{id}", projectForAdmin)
                        .header(AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "projectName": "Admin Updated"
                                }
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/projects/{id}", projectForOwner)
                        .header(AUTHORIZATION, bearer(owner)))
                .andExpect(status().isOk());
    }

    @Test
    void adminCannotDeleteTeamProject() throws Exception {
        Long teamId = createTeam(owner, "Admin Delete Team");
        addMember(owner, teamId, admin.getId(), TeamRole.ADMIN);
        Long projectId = createTeamProject(owner, teamId, "Admin Delete Target");

        mockMvc.perform(delete("/api/projects/{id}", projectId)
                        .header(AUTHORIZATION, bearer(admin)))
                .andExpect(status().isForbidden());
    }

    @Test
    void nonMemberCannotViewTeamProject() throws Exception {
        Long teamId = createTeam(owner, "Private Project Team");
        Long projectId = createTeamProject(owner, teamId, "Private Team Project");

        mockMvc.perform(get("/api/projects/{id}", projectId)
                        .header(AUTHORIZATION, bearer(outsider)))
                .andExpect(status().isNotFound());
    }

    @Test
    void taskAuthorizationFollowsTeamRoles() throws Exception {
        Long teamId = createTeam(owner, "Task Team");
        addMember(owner, teamId, admin.getId(), TeamRole.ADMIN);
        addMember(owner, teamId, member.getId(), TeamRole.MEMBER);
        Long projectId = createTeamProject(owner, teamId, "Task Project");
        Long taskId = createTask(owner, projectId);

        mockMvc.perform(get("/api/tasks/project/{projectId}", projectId)
                        .header(AUTHORIZATION, bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));

        mockMvc.perform(put("/api/tasks/{id}", taskId)
                        .header(AUTHORIZATION, bearer(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(taskJson("Blocked Task", "Blocked", "DEVAM_EDIYOR")))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/tasks/{id}", taskId)
                        .header(AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(taskJson("Updated Task", "Updated", "TAMAMLANDI")))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/tasks/{id}", taskId)
                        .header(AUTHORIZATION, bearer(outsider)))
                .andExpect(status().isForbidden());
    }

    @Test
    void teamWithAttachedProjectsCannotBeDeleted() throws Exception {
        Long teamId = createTeam(owner, "Project Attached Team");
        createTeamProject(owner, teamId, "Attached Project");

        mockMvc.perform(delete("/api/teams/{teamId}", teamId)
                        .header(AUTHORIZATION, bearer(owner)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void projectListReturnsPersonalAndJoinedTeamProjectsWithoutDuplicates() throws Exception {
        Long teamId = createTeam(owner, "List Team");
        addMember(owner, teamId, member.getId(), TeamRole.MEMBER);
        createPersonalProject(member, "Member Personal");
        createTeamProject(owner, teamId, "Joined Team Project");

        mockMvc.perform(get("/api/projects")
                        .header(AUTHORIZATION, bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
    }

    private Long createTeam(User creator, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/teams")
                        .header(AUTHORIZATION, bearer(creator))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "%s",
                                  "description": "Team description"
                                }
                                """.formatted(name)))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("id").asLong();
    }

    private void addMember(User actor, Long teamId, Long userId, TeamRole role) throws Exception {
        mockMvc.perform(post("/api/teams/{teamId}/members", teamId)
                        .header(AUTHORIZATION, bearer(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userId": %d,
                                  "role": "%s"
                                }
                                """.formatted(userId, role.name())))
                .andExpect(status().isOk());
    }

    private Long createPersonalProject(User actor, String name) throws Exception {
        mockMvc.perform(post("/api/projects")
                        .header(AUTHORIZATION, bearer(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "projectName": "%s",
                                  "description": "Personal description"
                                }
                                """.formatted(name)))
                .andExpect(status().isOk());

        return latestAccessibleProject(actor).getId();
    }

    private Long createTeamProject(User actor, Long teamId, String name) throws Exception {
        mockMvc.perform(post("/api/projects")
                        .header(AUTHORIZATION, bearer(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(teamProjectJson(teamId, name)))
                .andExpect(status().isOk());

        return latestAccessibleProject(actor).getId();
    }

    private Long createTask(User actor, Long projectId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/tasks/{projectId}", projectId)
                        .header(AUTHORIZATION, bearer(actor))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(taskJson("Initial Task", "Description", "DEVAM_EDIYOR")))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("id").asLong();
    }

    private Project latestAccessibleProject(User actor) {
        return projectRepository.findAccessibleProjects(actor.getId()).getFirst();
    }

    private String teamProjectJson(Long teamId, String name) {
        return """
                {
                  "projectName": "%s",
                  "description": "Team description",
                  "teamId": %d
                }
                """.formatted(name, teamId);
    }

    private String taskJson(String title, String description, String status) {
        return """
                {
                  "title": "%s",
                  "description": "%s",
                  "status": "%s"
                }
                """.formatted(title, description, status);
    }

    @Test
    void testRemovedMemberTaskCleanup() throws Exception {
        // 1. Create a Team
        Long teamId = createTeam(owner, "Cleanup Team");
        // 2. Add member to the Team
        addMember(owner, teamId, member.getId(), TeamRole.MEMBER);
        
        // 3. Create a Project for the Team
        Long projectId = createTeamProject(owner, teamId, "Cleanup Project");
        
        // 4. Create tasks in the project
        Long taskPendingId = createTask(owner, projectId);
        Long taskAcceptedId = createTask(owner, projectId);
        Long taskRejectedId = createTask(owner, projectId);
        
        // 5. Assign tasks to the member
        mockMvc.perform(put("/api/tasks/{id}/assignee", taskPendingId)
                        .header(AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\": %d}".formatted(member.getId())))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/tasks/{id}/assignee", taskAcceptedId)
                        .header(AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\": %d}".formatted(member.getId())))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/tasks/{id}/assignee", taskRejectedId)
                        .header(AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\": %d}".formatted(member.getId())))
                .andExpect(status().isOk());

        // 6. Member accepts taskAcceptedId
        mockMvc.perform(post("/api/tasks/{id}/assignment/accept", taskAcceptedId)
                        .header(AUTHORIZATION, bearer(member)))
                .andExpect(status().isOk());

        // 7. Member rejects taskRejectedId
        mockMvc.perform(post("/api/tasks/{id}/assignment/reject", taskRejectedId)
                        .header(AUTHORIZATION, bearer(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\": \"Too busy\"}"))
                .andExpect(status().isOk());

        // Create tasks in another team/project for the same member to verify isolation
        Long otherTeamId = createTeam(owner, "Other Team");
        addMember(owner, otherTeamId, member.getId(), TeamRole.MEMBER);
        Long otherProjectId = createTeamProject(owner, otherTeamId, "Other Project");
        Long otherTaskId = createTask(owner, otherProjectId);
        mockMvc.perform(put("/api/tasks/{id}/assignee", otherTaskId)
                        .header(AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\": %d}".formatted(member.getId())))
                .andExpect(status().isOk());

        // 8. Owner removes the member from "Cleanup Team"
        mockMvc.perform(delete("/api/teams/{teamId}/members/{userId}", teamId, member.getId())
                        .header(AUTHORIZATION, bearer(owner)))
                .andExpect(status().isNoContent());

        // 9. Verify taskPendingId, taskAcceptedId, taskRejectedId are now UNASSIGNED and have assignedUser == null
        org.assertj.core.api.Assertions.assertThat(taskRepository.findById(taskPendingId).orElseThrow().getAssignedUser()).isNull();
        org.assertj.core.api.Assertions.assertThat(taskRepository.findById(taskPendingId).orElseThrow().getAssignmentStatus()).isEqualTo(com.teamtime.entity.AssignmentStatus.UNASSIGNED);

        org.assertj.core.api.Assertions.assertThat(taskRepository.findById(taskAcceptedId).orElseThrow().getAssignedUser()).isNull();
        org.assertj.core.api.Assertions.assertThat(taskRepository.findById(taskAcceptedId).orElseThrow().getAssignmentStatus()).isEqualTo(com.teamtime.entity.AssignmentStatus.UNASSIGNED);

        org.assertj.core.api.Assertions.assertThat(taskRepository.findById(taskRejectedId).orElseThrow().getAssignedUser()).isNull();
        org.assertj.core.api.Assertions.assertThat(taskRepository.findById(taskRejectedId).orElseThrow().getAssignmentStatus()).isEqualTo(com.teamtime.entity.AssignmentStatus.UNASSIGNED);
        org.assertj.core.api.Assertions.assertThat(taskRepository.findById(taskRejectedId).orElseThrow().getRejectionReason()).isNull();

        // 10. Verify otherTaskId still has assignedUser == member
        org.assertj.core.api.Assertions.assertThat(taskRepository.findById(otherTaskId).orElseThrow().getAssignedUser().getId()).isEqualTo(member.getId());
    }

    private String bearer(User user) {
        return "Bearer " + jwtService.generateToken(user);
    }
}
