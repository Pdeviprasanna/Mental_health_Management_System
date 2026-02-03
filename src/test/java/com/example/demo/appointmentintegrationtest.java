package com.example.mhms.integration;

import com.example.mhms.dto.AppointmentDTO;
import com.example.mhms.entity.Appointment;
import com.example.mhms.entity.User;
import com.example.mhms.entity.Professional;
import com.example.mhms.repository.AppointmentRepository;
import com.example.mhms.repository.UserRepository;
import com.example.mhms.repository.ProfessionalRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import static org.hamcrest.CoreMatchers.is;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AppointmentIntegrationTest {
    
    @Autowired
    private MockMvc mockMvc;
    
    @Autowired
    private AppointmentRepository appointmentRepository;
    
    @Autowired
    private UserRepository userRepository;
    
    @Autowired
    private ProfessionalRepository professionalRepository;
    
    @Autowired
    private ObjectMapper objectMapper;
    
    private User testUser;
    private Professional testProfessional;
    private AppointmentDTO appointmentDTO;
    
    @BeforeEach
    void setUp() {
        appointmentRepository.deleteAll();
        userRepository.deleteAll();
        professionalRepository.deleteAll();
        
        // Create test user
        testUser = new User();
        testUser.setName("John Doe");
        testUser.setEmail("john@example.com");
        testUser.setPhone("1234567890");
        testUser = userRepository.save(testUser);
        
        // Create test professional
        testProfessional = new Professional();
        testProfessional.setName("Dr. Sarah Wilson");
        testProfessional.setEmail("sarah@therapy.com");
        testProfessional.setPhone("1112223333");
        testProfessional.setSpecialization("Clinical Psychologist");
        testProfessional.setLicenseNumber("PSY123456");
        testProfessional = professionalRepository.save(testProfessional);
        
        // Create appointment DTO
        appointmentDTO = new AppointmentDTO();
        appointmentDTO.setUserId(testUser.getId());
        appointmentDTO.setProfessionalId(testProfessional.getId());
        appointmentDTO.setAppointmentDateTime(LocalDateTime.now().plusDays(1).with(LocalTime.of(14, 0))); // Tomorrow at 2 PM
        appointmentDTO.setStatus("SCHEDULED");
        appointmentDTO.setNotes("Initial consultation");
    }
    
    @Test
    void createAppointment_WithValidData_ShouldReturnCreated() throws Exception {
        // Act
        ResultActions response = mockMvc.perform(post("/api/appointments")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(appointmentDTO)));
        
        // Assert
        response.andExpect(status().isCreated())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.status", is("SCHEDULED")));
        
        // Verify database
        List<Appointment> appointments = appointmentRepository.findAll();
        assertEquals(1, appointments.size());
        assertEquals("SCHEDULED", appointments.get(0).getStatus());
    }
    
    @Test
    void createAppointment_WithPastDate_ShouldReturnBadRequest() throws Exception {
        // Arrange
        appointmentDTO.setAppointmentDateTime(LocalDateTime.now().minusDays(1));
        
        // Act
        ResultActions response = mockMvc.perform(post("/api/appointments")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(appointmentDTO)));
        
        // Assert
        response.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode", is("VALIDATION_ERROR")));
    }
    
    @Test
    void createAppointment_WithOutsideBusinessHours_ShouldReturnBadRequest() throws Exception {
        // Arrange
        appointmentDTO.setAppointmentDateTime(LocalDateTime.now().plusDays(1).with(LocalTime.of(19, 0))); // 7 PM
        
        // Act
        ResultActions response = mockMvc.perform(post("/api/appointments")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(appointmentDTO)));
        
        // Assert
        response.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode", is("BUSINESS_RULE_VIOLATION")));
    }
    
    @Test
    void createAppointment_WithWeekendDate_ShouldReturnBadRequest() throws Exception {
        // Arrange
        // Find a Saturday
        LocalDateTime saturday = LocalDateTime.now();
        while (saturday.getDayOfWeek().getValue() != 6) {
            saturday = saturday.plusDays(1);
        }
        appointmentDTO.setAppointmentDateTime(saturday.with(LocalTime.of(10, 0)));
        
        // Act
        ResultActions response = mockMvc.perform(post("/api/appointments")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(appointmentDTO)));
        
        // Assert
        response.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode", is("BUSINESS_RULE_VIOLATION")));
    }
    
    @Test
    void createAppointment_WithAppointmentConflict_ShouldReturnConflict() throws Exception {
        // Arrange - Create first appointment
        Appointment existingAppointment = new Appointment();
        existingAppointment.setUser(testUser);
        existingAppointment.setProfessional(testProfessional);
        existingAppointment.setAppointmentDateTime(appointmentDTO.getAppointmentDateTime());
        existingAppointment.setStatus("SCHEDULED");
        appointmentRepository.save(existingAppointment);
        
        // Create conflicting appointment (within 1 hour)
        appointmentDTO.setAppointmentDateTime(appointmentDTO.getAppointmentDateTime().plusMinutes(30));
        
        // Act
        ResultActions response = mockMvc.perform(post("/api/appointments")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(appointmentDTO)));
        
        // Assert
        response.andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode", is("APPOINTMENT_CONFLICT")));
    }
    
    @Test
    void getAllAppointments_ShouldReturnAllAppointments() throws Exception {
        // Arrange
        Appointment appointment1 = createTestAppointment(LocalDateTime.now().plusDays(1).with(LocalTime.of(10, 0)));
        Appointment appointment2 = createTestAppointment(LocalDateTime.now().plusDays(2).with(LocalTime.of(11, 0)));
        
        appointmentRepository.save(appointment1);
        appointmentRepository.save(appointment2);
        
        // Act
        ResultActions response = mockMvc.perform(get("/api/appointments")
                .contentType(MediaType.APPLICATION_JSON));
        
        // Assert
        response.andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.size()", is(2)));
    }
    
    @Test
    void getAppointmentById_WithValidId_ShouldReturnAppointment() throws Exception {
        // Arrange
        Appointment savedAppointment = appointmentRepository.save(createTestAppointment());
        
        // Act
        ResultActions response = mockMvc.perform(
                get("/api/appointments/{id}", savedAppointment.getId())
                .contentType(MediaType.APPLICATION_JSON));
        
        // Assert
        response.andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.id", is(savedAppointment.getId().intValue())))
                .andExpect(jsonPath("$.data.status", is("SCHEDULED")));
    }
    
    @Test
    void updateAppointment_WithValidData_ShouldUpdateAppointment() throws Exception {
        // Arrange
        Appointment savedAppointment = appointmentRepository.save(createTestAppointment());
        appointmentDTO.setStatus("RESCHEDULED");
        appointmentDTO.setNotes("Updated notes");
        
        // Act
        ResultActions response = mockMvc.perform(put("/api/appointments/{id}", savedAppointment.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(appointmentDTO)));
        
        // Assert
        response.andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.status", is("RESCHEDULED")))
                .andExpect(jsonPath("$.data.notes", is("Updated notes")));
        
        // Verify database update
        Appointment updatedAppointment = appointmentRepository.findById(savedAppointment.getId()).orElseThrow();
        assertEquals("RESCHEDULED", updatedAppointment.getStatus());
        assertEquals("Updated notes", updatedAppointment.getNotes());
    }
    
    @Test
    void getAppointmentsByUser_ShouldReturnUserAppointments() throws Exception {
        // Arrange
        Appointment appointment1 = createTestAppointment(LocalDateTime.now().plusDays(1));
        Appointment appointment2 = createTestAppointment(LocalDateTime.now().plusDays(2));
        
        appointmentRepository.save(appointment1);
        appointmentRepository.save(appointment2);
        
        // Act
        ResultActions response = mockMvc.perform(
                get("/api/appointments/user/{userId}", testUser.getId())
                .contentType(MediaType.APPLICATION_JSON));
        
        // Assert
        response.andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.size()", is(2)));
    }
    
    @Test
    void getAppointmentsByProfessional_ShouldReturnProfessionalAppointments() throws Exception {
        // Arrange
        Appointment appointment1 = createTestAppointment(LocalDateTime.now().plusDays(1));
        Appointment appointment2 = createTestAppointment(LocalDateTime.now().plusDays(2));
        
        appointmentRepository.save(appointment1);
        appointmentRepository.save(appointment2);
        
        // Act
        ResultActions response = mockMvc.perform(
                get("/api/appointments/professional/{professionalId}", testProfessional.getId())
                .contentType(MediaType.APPLICATION_JSON));
        
        // Assert
        response.andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.size()", is(2)));
    }
    
    @Test
    void updateAppointmentStatus_WithValidStatus_ShouldUpdateStatus() throws Exception {
        // Arrange
        Appointment savedAppointment = appointmentRepository.save(createTestAppointment());
        
        // Act
        ResultActions response = mockMvc.perform(
                patch("/api/appointments/{id}/status", savedAppointment.getId())
                .param("status", "COMPLETED")
                .contentType(MediaType.APPLICATION_JSON));
        
        // Assert
        response.andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.status", is("COMPLETED")));
        
        // Verify database update
        Appointment updatedAppointment = appointmentRepository.findById(savedAppointment.getId()).orElseThrow();
        assertEquals("COMPLETED", updatedAppointment.getStatus());
    }
    
    @Test
    void deleteAppointment_WithValidId_ShouldDeleteAppointment() throws Exception {
        // Arrange
        Appointment savedAppointment = createTestAppointment();
        // Set appointment far in the future to allow deletion
        savedAppointment.setAppointmentDateTime(LocalDateTime.now().plusDays(10));
        savedAppointment = appointmentRepository.save(savedAppointment);
        
        // Act
        ResultActions response = mockMvc.perform(
                delete("/api/appointments/{id}", savedAppointment.getId())
                .contentType(MediaType.APPLICATION_JSON));
        
        // Assert
        response.andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)));
        
        // Verify database deletion
        assertFalse(appointmentRepository.existsById(savedAppointment.getId()));
    }
    
    @Test
    void getAppointmentsByStatus_ShouldReturnFilteredAppointments() throws Exception {
        // Arrange
        Appointment scheduled = createTestAppointment(LocalDateTime.now().plusDays(1));
        scheduled.setStatus("SCHEDULED");
        
        Appointment completed = createTestAppointment(LocalDateTime.now().plusDays(2));
        completed.setStatus("COMPLETED");
        
        appointmentRepository.save(scheduled);
        appointmentRepository.save(completed);
        
        // Act
        ResultActions response = mockMvc.perform(
                get("/api/appointments/status/{status}", "SCHEDULED")
                .contentType(MediaType.APPLICATION_JSON));
        
        // Assert
        response.andExpect(status().isOk())
                .andExpect(jsonPath("$.success", is(true)))
                .andExpect(jsonPath("$.data.size()", is(1)))
                .andExpect(jsonPath("$.data[0].status", is("SCHEDULED")));
    }
    
    private Appointment createTestAppointment() {
        return createTestAppointment(LocalDateTime.now().plusDays(1).with(LocalTime.of(14, 0)));
    }
    
    private Appointment createTestAppointment(LocalDateTime dateTime) {
        Appointment appointment = new Appointment();
        appointment.setUser(testUser);
        appointment.setProfessional(testProfessional);
        appointment.setAppointmentDateTime(dateTime);
        appointment.setStatus("SCHEDULED");
        appointment.setNotes("Test appointment");
        appointment.setCreatedAt(LocalDateTime.now());
        return appointment;
    }
}