package Gestion.Clinique.Samake.Repository;


import Gestion.Clinique.Samake.Model.Ticket;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.List;

@Repository
public interface TicketRepository extends JpaRepository<Ticket, Long> {
    long countByEtat(String enAttente);

    /** Nombre de tickets par jour de création, calculé par la base (pas de chargement des tickets). */
    @Query("select cast(t.dateCreation as LocalDate), count(t) from Ticket t group by cast(t.dateCreation as LocalDate)")
    List<Object[]> compterParJour();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Ticket> findForUpdateById(Long id);

    @Query("""
            select t from Ticket t join fetch t.patient p
            where :terme = '' or locate(:terme, lower(concat(coalesce(p.nom, ''), ' ', coalesce(p.prenom, '')))) > 0
                or locate(:terme, lower(concat(coalesce(p.prenom, ''), ' ', coalesce(p.nom, '')))) > 0
                or t.id = :numero
            order by t.id desc
            """)
    Slice<Ticket> rechercherPourCaisse(String terme, Long numero, Pageable page);
}
