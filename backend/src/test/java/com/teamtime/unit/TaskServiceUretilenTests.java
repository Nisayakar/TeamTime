package com.teamtime.unit;

import com.teamtime.dto.TaskResponse;
import com.teamtime.entity.Task;
import com.teamtime.repository.ProjectRepository;
import com.teamtime.repository.TaskAssignmentHistoryRepository;
import com.teamtime.repository.TaskCommentRepository;
import com.teamtime.repository.TaskRepository;
import com.teamtime.repository.TeamMemberRepository;
import com.teamtime.repository.UserRepository;
import com.teamtime.service.NotificationService;
import com.teamtime.service.TaskAttachmentService;
import com.teamtime.service.TaskService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskServiceUretilenTests {

    @Mock
    private TaskRepository taskRepository;
    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private TeamMemberRepository teamMemberRepository;
    @Mock
    private NotificationService notificationService;
    @Mock
    private UserRepository userRepository;
    @Mock
    private TaskAssignmentHistoryRepository taskAssignmentHistoryRepository;
    @Mock
    private TaskCommentRepository taskCommentRepository;
    @Mock
    private TaskAttachmentService taskAttachmentService;

    @InjectMocks
    private TaskService taskService;

    @Test
    @DisplayName("convertToResponse: projesi olmayan görevde projectId ve projectName null döner (getRecentTasks)")
    void projesizGorevIcinProjeAlanlariNullDonerRecentTasks() {
        // Hazırla
        Long userId = 1L;
        Task task = new Task();
        task.setId(100L);
        task.setTitle("Projesiz Görev");
        task.setDescription("Açıklama");
        task.setStatus("YAPILACAK");
        task.setProject(null);

        when(taskRepository.findAccessibleTasksOrderByIdDesc(userId)).thenReturn(List.of(task));

        // Çalıştır
        List<TaskResponse> responses = taskService.getRecentTasks(userId);

        // Kontrol et
        assertEquals(1, responses.size());
        TaskResponse res = responses.get(0);
        assertEquals(100L, res.getId());
        assertNull(res.getProjectId());
        assertNull(res.getProjectName());
    }

    @Test
    @DisplayName("convertToResponse: projesi olmayan görevde projectId ve projectName null döner (getTasksAssignedToMe)")
    void projesizGorevIcinProjeAlanlariNullDonerTasksAssignedToMe() {
        // Hazırla
        Long userId = 2L;
        Task task = new Task();
        task.setId(200L);
        task.setTitle("Bana Atanan Projesiz Görev");
        task.setDescription("Detay");
        task.setStatus("DEVAM_EDIYOR");
        task.setProject(null);

        when(taskRepository.findTasksAssignedToUser(userId)).thenReturn(List.of(task));

        // Çalıştır
        List<TaskResponse> responses = taskService.getTasksAssignedToMe(userId);

        // Kontrol et
        assertEquals(1, responses.size());
        TaskResponse res = responses.get(0);
        assertEquals(200L, res.getId());
        assertNull(res.getProjectId());
        assertNull(res.getProjectName());
    }
}
