package Gestion.Clinique.Samake.Repository;

import Gestion.Clinique.Samake.Model.Facture;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface FactureRepository extends JpaRepository<Facture, Long> {
    /** Parmi ces analyses, celles qui figurent sur une facture soldée. */
    @org.springframework.data.jpa.repository.Query("select l.analyseId from Facture f join f.lignes l where f.ticket.estPaye = true and l.analyseId in :ids")
    java.util.Set<Integer> analysesReglees(@org.springframework.data.repository.query.Param("ids") java.util.Collection<Integer> ids);

    Optional<Facture> findByTicket_Id(Long ticketId);
    java.util.List<Facture> findByTicket_IdIn(java.util.Collection<Long> tickets);
    boolean existsByTicket_Id(Long ticketId);
}
