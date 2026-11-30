package Gestion.Clinique.Samake.Repository;


import Gestion.Clinique.Samake.Model.Ticket;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface TicketRepository extends JpaRepository<Ticket, Long> {
    long countByEtat(String enAttente);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Ticket> findForUpdateById(Long id);
}
