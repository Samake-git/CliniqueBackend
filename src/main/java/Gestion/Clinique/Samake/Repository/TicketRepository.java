package Gestion.Clinique.Samake.Repository;


import org.springframework.data.domain.Page;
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
    /** Dernière visite d'un patient (fiche d'identification). */
    java.util.Optional<Ticket> findFirstByPatient_IdOrderByDateCreationDesc(Long patientId);

    @Query("select distinct t.ticket.id from Triage t where t.ticket.id in :ids")
    java.util.Set<Long> triesParmi(@org.springframework.data.repository.query.Param("ids") java.util.Collection<Long> ids);

    @Query("select c.ticket.id from Consultation c where c.ticket.id in :ids")
    java.util.Set<Long> consultesParmi(@org.springframework.data.repository.query.Param("ids") java.util.Collection<Long> ids);

    long countByEtat(String enAttente);

    /** Nombre de tickets par jour de création, calculé par la base (pas de chargement des tickets). */
    @Query("select cast(t.dateCreation as LocalDate), count(t) from Ticket t group by cast(t.dateCreation as LocalDate)")
    List<Object[]> compterParJour();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Ticket> findForUpdateById(Long id);

    /** Visites ouvertes d'un patient (pas encore vues en consultation), créées depuis la date donnée. */
    @Query("""
            select t.id from Ticket t where t.patient.id = :patient and t.dateCreation >= :depuis
              and (t.etat is null or t.etat <> 'Traiter')
              and not exists (select c.id from Consultation c where c.ticket = t)
            order by t.id desc""")
    List<Long> visitesOuvertes(@org.springframework.data.repository.query.Param("patient") Long patient,
                               @org.springframework.data.repository.query.Param("depuis") java.util.Date depuis);

    @Query("""
            select t from Ticket t join fetch t.patient p
            where :terme = '' or locate(:terme, lower(concat(coalesce(p.nom, ''), ' ', coalesce(p.prenom, '')))) > 0
                or locate(:terme, lower(concat(coalesce(p.prenom, ''), ' ', coalesce(p.nom, '')))) > 0
                or t.id = :numero
            order by t.id desc
            """)
    Slice<Ticket> rechercherPourCaisse(String terme, Long numero, Pageable page);

    /** File d'accueil, une page à la fois, filtrée par patient, téléphone, motif saisi ou numéro de ticket. */
    @Query("""
        select t from Ticket t left join t.patient p where :motif = '%%'
          or lower(concat(coalesce(p.prenom, ''), ' ', coalesce(p.nom, ''), ' ', coalesce(t.tel, ''), ' ',
                          coalesce(t.description, ''), ' ', cast(t.id as string))) like :motif escape '\\'
        """)
    Page<Ticket> rechercher(String motif, Pageable page);

    /** Visites avec patient, pas encore soldées, depuis la date donnée : file des impayés de la caisse. */
    @Query("""
            select t from Ticket t join fetch t.patient p left join fetch t.motifConsultation
            where t.estPaye = false and t.dateCreation >= :depuis order by t.id asc""")
    List<Ticket> nonSoldeesDepuis(@org.springframework.data.repository.query.Param("depuis") java.util.Date depuis);
}
