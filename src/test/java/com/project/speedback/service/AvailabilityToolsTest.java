package com.project.speedback.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.project.speedback.config.SlotConfiguration;
import com.project.speedback.dto.CommonFreeSlots;
import com.project.speedback.entity.TeamMember;
import com.project.speedback.repository.BookingRepository;
import com.project.speedback.repository.TeamMemberRepository;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class AvailabilityToolsTest {

  @Mock private BookingRepository bookingRepository;
  @Mock private TeamMemberRepository teamMemberRepository;
  private SlotConfiguration slots;
  private AvailabilityTools tools;

  @BeforeEach
  void setUp() {
    slots = new SlotConfiguration();
    tools = toolsFor("Find slots for me and Riju.");
  }

  private AvailabilityTools toolsFor(String message) {
    return new AvailabilityTools(bookingRepository, slots, teamMemberRepository, 1L, message);
  }

  @Test
  void shouldReturnAllSlotsWhenNoBookingsExist() {
    knownTeammate();
    when(bookingRepository.findBusySlotsForMembers(List.of(1L, 2L))).thenReturn(Set.of());

    assertEquals(new CommonFreeSlots(List.of(1, 2, 3), 15), tools.findCommonFreeSlots("Riju"));
    verify(bookingRepository).findBusySlotsForMembers(List.of(1L, 2L));
  }

  @Test
  void shouldExcludeBusySlotsAndUseConfiguredCountAndDuration() {
    knownTeammate();
    slots.setCount(5);
    slots.setDurationMinutes(20);
    when(bookingRepository.findBusySlotsForMembers(List.of(1L, 2L))).thenReturn(Set.of(1, 3, 5, 6));

    assertEquals(new CommonFreeSlots(List.of(2, 4), 20), tools.findCommonFreeSlots("Riju"));
  }

  @Test
  void shouldReturnEmptyListWhenNoCommonSlotExists() {
    knownTeammate();
    when(bookingRepository.findBusySlotsForMembers(List.of(1L, 2L))).thenReturn(Set.of(1, 2, 3));

    assertEquals(new CommonFreeSlots(List.of(), 15), tools.findCommonFreeSlots("Riju"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"riju", "Rij", "Alice", "", " "})
  void shouldRejectNamesNotMentionedVerbatim(String name) {
    assertEquals(
        HttpStatus.BAD_REQUEST,
        assertThrows(ResponseStatusException.class, () -> tools.findCommonFreeSlots(name))
            .getStatusCode());
    verifyNoInteractions(teamMemberRepository, bookingRepository);
  }

  @Test
  void shouldRejectMissingExactName() {
    when(teamMemberRepository.findByName("Riju")).thenReturn(List.of());
    assertEquals(
        HttpStatus.NOT_FOUND,
        assertThrows(ResponseStatusException.class, () -> tools.findCommonFreeSlots("Riju"))
            .getStatusCode());
    verifyNoInteractions(bookingRepository);
  }

  @Test
  void shouldRejectDuplicateNames() {
    when(teamMemberRepository.findByName("Riju"))
        .thenReturn(
            List.of(
                TeamMember.builder().id(2L).name("Riju").build(),
                TeamMember.builder().id(3L).name("Riju").build()));
    assertEquals(
        HttpStatus.BAD_REQUEST,
        assertThrows(ResponseStatusException.class, () -> tools.findCommonFreeSlots("Riju"))
            .getStatusCode());
    verifyNoInteractions(bookingRepository);
  }

  @Test
  void shouldRejectSelf() {
    when(teamMemberRepository.findByName("Riju"))
        .thenReturn(List.of(TeamMember.builder().id(1L).name("Riju").build()));
    assertEquals(
        HttpStatus.BAD_REQUEST,
        assertThrows(ResponseStatusException.class, () -> tools.findCommonFreeSlots("Riju"))
            .getStatusCode());
    verifyNoInteractions(bookingRepository);
  }

  @Test
  void shouldNotUsePartialDatabaseNameOrDifferentCase() {
    when(teamMemberRepository.findByName("Riju"))
        .thenReturn(
            List.of(
                TeamMember.builder().id(2L).name("Riju Chavan").build(),
                TeamMember.builder().id(3L).name("riju").build()));
    assertEquals(
        HttpStatus.NOT_FOUND,
        assertThrows(ResponseStatusException.class, () -> tools.findCommonFreeSlots("Riju"))
            .getStatusCode());
    verifyNoInteractions(bookingRepository);
  }

  @Test
  void shouldSupportFullNamesWithSpacesAndPunctuation() {
    String name = "Riju O'Neil (QA)";
    tools = toolsFor("Find all common free slots for me and " + name + ".");
    when(teamMemberRepository.findByName(name))
        .thenReturn(List.of(TeamMember.builder().id(2L).name(name).build()));
    when(bookingRepository.findBusySlotsForMembers(List.of(1L, 2L))).thenReturn(Set.of());
    assertEquals(List.of(1, 2, 3), tools.findCommonFreeSlots(name).slotNumbers());
  }

  @ParameterizedTest
  @ValueSource(strings = {"Riju", "Alice"})
  void shouldRejectRepeatedOrDifferentTeammateInvocation(String secondName) {
    tools = toolsFor("Find slots for Riju and Alice.");
    knownTeammate();
    when(bookingRepository.findBusySlotsForMembers(List.of(1L, 2L))).thenReturn(Set.of());
    CommonFreeSlots result = tools.findCommonFreeSlots("Riju");
    assertEquals(result, tools.verifiedSlots());
    ResponseStatusException exception =
        assertThrows(ResponseStatusException.class, () -> tools.findCommonFreeSlots(secondName));
    assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
    verify(bookingRepository).findBusySlotsForMembers(List.of(1L, 2L));
    verify(teamMemberRepository, never()).findByName("Alice");
  }

  private void knownTeammate() {
    when(teamMemberRepository.findByName("Riju"))
        .thenReturn(List.of(TeamMember.builder().id(2L).name("Riju").build()));
  }
}
