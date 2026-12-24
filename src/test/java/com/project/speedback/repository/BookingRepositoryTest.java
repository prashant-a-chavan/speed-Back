package com.project.speedback.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.project.speedback.entity.Booking;
import com.project.speedback.entity.TeamMember;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.ActiveProfiles;

@DataJpaTest(
    properties = {
      "spring.config.import=",
      "spring.flyway.enabled=false",
      "spring.jpa.hibernate.ddl-auto=create-drop",
      "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
    })
@ActiveProfiles("test")
class BookingRepositoryTest {

  @Autowired private BookingRepository bookingRepository;
  @Autowired private TestEntityManager entityManager;
  @Autowired private TeamMemberRepository teamMemberRepository;

  @Test
  void shouldFindExactDisplayedNamesWithoutPartialOrCaseInsensitiveMatches() {
    TeamMember first = member("first");
    first.setName("Riju");
    TeamMember duplicate = member("second");
    duplicate.setName("Riju");
    member("riju");
    member("Riju Chavan");
    entityManager.flush();

    assertEquals(
        Set.of(first.getId(), duplicate.getId()),
        teamMemberRepository.findByName("Riju").stream()
            .map(TeamMember::getId)
            .collect(java.util.stream.Collectors.toSet()));
    assertEquals(List.of(), teamMemberRepository.findByName("Rij"));
  }

  @Test
  void shouldFindBothParticipantsBusyInEitherRoleAndIgnoreUnrelatedBookings() {
    TeamMember me = member("me");
    TeamMember teammate = member("teammate");
    TeamMember third = member("third");
    TeamMember fourth = member("fourth");
    booking(me, third, 1);
    booking(third, me, 2);
    booking(teammate, fourth, 3);
    booking(fourth, teammate, 4);
    booking(third, fourth, 5);
    entityManager.flush();

    assertEquals(
        Set.of(1, 2, 3, 4),
        bookingRepository.findBusySlotsForMembers(List.of(me.getId(), teammate.getId())));
  }

  private TeamMember member(String username) {
    return entityManager.persist(
        TeamMember.builder()
            .name(username)
            .username(username)
            .passwordHash("not-a-real-password-hash")
            .build());
  }

  private void booking(TeamMember booker, TeamMember bookie, int slot) {
    entityManager.persist(Booking.builder().booker(booker).bookie(bookie).slotNumber(slot).build());
  }
}
