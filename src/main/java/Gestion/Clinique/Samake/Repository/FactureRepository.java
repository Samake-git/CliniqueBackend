package Gestion.Clinique.Samake.Repository;

import Gestion.Clinique.Samake.Model.Facture;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface FactureRepository extends JpaRepository<Facture, Long> {
    Optional<Facture> findByTicket_Id(Long ticketId);
    boolean existsByTicket_Id(Long ticketId);
}
