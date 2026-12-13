package Gestion.Clinique.Samake.Repository;

import Gestion.Clinique.Samake.Model.Triage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TriageRepository extends JpaRepository<Triage, Long> {
    List<Triage> findByTicket_IdOrderByRevisionDesc(Long ticketId);
    Optional<Triage> findFirstByTicket_IdOrderByRevisionDesc(Long ticketId);

    /** Dernier poids et dernière taille mesurés au triage, pour l'en-tête de la feuille de température. */
    Optional<Triage> findFirstByTicket_Patient_IdAndPoidsIsNotNullOrderByDateSaisieDescIdDesc(Long patientId);

    Optional<Triage> findFirstByTicket_Patient_IdAndTailleIsNotNullOrderByDateSaisieDescIdDesc(Long patientId);
    boolean existsByTicket_Id(Long ticketId);
}
