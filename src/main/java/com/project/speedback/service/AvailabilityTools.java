package com.project.speedback.service;

import com.project.speedback.config.SlotConfiguration;
import com.project.speedback.dto.CommonFreeSlots;
import com.project.speedback.entity.TeamMember;
import com.project.speedback.repository.BookingRepository;
import com.project.speedback.repository.TeamMemberRepository;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

@Slf4j
public class AvailabilityTools {

  private final BookingRepository bookingRepository;
  private final SlotConfiguration slotConfiguration;
  private final TeamMemberRepository teamMemberRepository;
  private final Long memberId;
  private final String message;
  private boolean invoked;
  private CommonFreeSlots verifiedSlots;

  public AvailabilityTools(
      BookingRepository bookingRepository,
      SlotConfiguration slotConfiguration,
      TeamMemberRepository teamMemberRepository,
      Long memberId,
      String message) {
    this.bookingRepository = bookingRepository;
    this.slotConfiguration = slotConfiguration;
    this.teamMemberRepository = teamMemberRepository;
    this.memberId = memberId;
    this.message = message;
  }

  @Tool(
      "Find current common free slots for the logged-in user and the teammate named in the"
          + " message. The name must exactly match the full, case-sensitive displayed name in"
          + " the database. Returns slot numbers and duration in minutes. An empty list means"
          + " no common availability. Read-only: this tool cannot create or cancel bookings.")
  public synchronized CommonFreeSlots findCommonFreeSlots(
      @P("The teammate's exact displayed name copied verbatim from the user message")
          String teammateName) {
    log.info("Availability tool started: tool=findCommonFreeSlots");
    try {
      if (invoked) {
        throw new ResponseStatusException(
            HttpStatus.BAD_REQUEST, "Ask about exactly one teammate once per message.");
      }
      invoked = true;
      TeamMember teammate = resolveTeammate(teammateName);

      List<Integer> slots = freeSlots(teammate.getId());
      log.info(
          "Availability tool completed: freeSlotCount={}, durationMinutes={}",
          slots.size(),
          slotConfiguration.getDurationMinutes());
      verifiedSlots =
          new CommonFreeSlots(List.copyOf(slots), slotConfiguration.getDurationMinutes());
      return verifiedSlots;
    } catch (ResponseStatusException ex) {
      log.warn(
          "Availability tool rejected: status={}, reason={}",
          ex.getStatusCode().value(),
          ex.getReason());
      throw ex;
    }
  }

  synchronized CommonFreeSlots verifiedSlots() {
    return verifiedSlots;
  }

  private TeamMember resolveTeammate(String teammateName) {
    if (!StringUtils.hasText(teammateName)
        || !Pattern.compile(
                "(?<![\\p{L}\\p{N}_])" + Pattern.quote(teammateName) + "(?![\\p{L}\\p{N}_])")
            .matcher(message)
            .find()) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Mention the teammate's exact displayed name in your message.");
    }
    List<TeamMember> matches =
        teamMemberRepository.findByName(teammateName).stream()
            .filter(member -> teammateName.equals(member.getName()))
            .toList();
    if (matches.isEmpty()) {
      throw new ResponseStatusException(
          HttpStatus.NOT_FOUND, "No teammate has that exact displayed name.");
    }
    if (matches.size() > 1) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST,
          "Multiple team members have that displayed name; cannot choose a teammate.");
    }
    TeamMember teammate = matches.getFirst();
    if (memberId.equals(teammate.getId())) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Choose a teammate other than yourself.");
    }
    return teammate;
  }

  private List<Integer> freeSlots(Long teammateId) {
    log.info("Availability busy-slot query started");
    Set<Integer> busySlots =
        bookingRepository.findBusySlotsForMembers(List.of(memberId, teammateId));
    log.info("Availability busy-slot query completed:busySlotCount={}", busySlots.size());
    return IntStream.rangeClosed(1, slotConfiguration.getCount())
        .filter(slot -> !busySlots.contains(slot))
        .boxed()
        .toList();
  }
}
