package com.project.speedback.repository;

import com.project.speedback.entity.Booking;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BookingRepository extends JpaRepository<Booking, Long> {
  @Query(
      "select distinct b.slotNumber from Booking b"
          + " where b.booker.id in :memberIds or b.bookie.id in :memberIds")
  Set<Integer> findBusySlotsForMembers(@Param("memberIds") List<Long> memberIds);

  Optional<Booking> findByBookerIdAndSlotNumber(Long bookerId, int slotNumber);

  Optional<Booking> findByBookieIdAndSlotNumber(Long bookieId, int slotNumber);
}
