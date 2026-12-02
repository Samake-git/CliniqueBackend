package Gestion.Clinique.Samake.Repository;

import Gestion.Clinique.Samake.Model.Triage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TriageRepository extends JpaRepository<Triage, Long> {
    List<Triage> findByTicket_IdOrderByRevisionDesc(Long ticketId);
    Optional<Triage> findFirstByTicket_IdOrderByRevisionDesc(Long ticketId);
    boolean existsByTicket_Id(Long ticketId);
}
