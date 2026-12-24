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

    Optional<Ticket> findFirstByNumero(Long numero);

    /** Visites ouvertes d'un patient (pas encore vues en consultation), créées entre les deux dates. */
    @Query("""
            select t.id from Ticket t where t.patient.id = :patient and t.dateCreation between :depuis and :jusqua
              and (t.etat is null or t.etat <> 'Traiter')
              and not exists (select c.id from Consultation c where c.ticket = t)
            order by t.id desc""")
    List<Long> visitesOuvertes(@org.springframework.data.repository.query.Param("patient") Long patient,
                               @org.springframework.data.repository.query.Param("depuis") java.util.Date depuis,
                               @org.springframework.data.repository.query.Param("jusqua") java.util.Date jusqua);

    @Query("""
            select t from Ticket t join fetch t.patient p
            where :terme = '' or locate(:terme, lower(concat(coalesce(p.nom, ''), ' ', coalesce(p.prenom, '')))) > 0
                or locate(:terme, lower(concat(coalesce(p.prenom, ''), ' ', coalesce(p.nom, '')))) > 0
                or t.numero = :numero
            order by t.id desc
            """)
    Slice<Ticket> rechercherPourCaisse(String terme, Long numero, Pageable page);

    /** Les mêmes sans recherche : les dernières visites, prises directement par leur ordre. */
    @Query("select t from Ticket t where t.patient is not null order by t.id desc")
    Slice<Ticket> dernieresVisites(Pageable page);

    /** File d'accueil, une page à la fois, filtrée par patient, téléphone, motif saisi ou numéro de ticket. */
    @Query("""
        select t from Ticket t left join t.patient p where :motif = '%%'
          or lower(concat(coalesce(p.prenom, ''), ' ', coalesce(p.nom, ''), ' ', coalesce(t.tel, ''), ' ',
                          coalesce(t.description, ''), ' ', cast(t.numero as string))) like :motif escape '\\'
        """)
    Page<Ticket> rechercher(String motif, Pageable page);

    /**
     * File d'accueil filtrée : recherche (patient, nº de dossier, téléphone, motif, nº de ticket), états, médecin
     * titulaire et date de création minimale. {@code tousEtats} vrai ignore la liste des états.
     */
    @Query("""
        select t from Ticket t left join t.patient p left join t.motifConsultation mc
        where (:motif = '%%'
               or lower(concat(coalesce(p.prenom, ''), ' ', coalesce(p.nom, ''), ' ', coalesce(p.numeroDossier, ''), ' ',
                               coalesce(t.tel, ''), ' ', coalesce(p.phone, ''), ' ', coalesce(t.description, ''), ' ',
                               coalesce(mc.nom, ''), ' ', cast(t.numero as string))) like :motif escape '\\'
               or (:numero is not null and t.numero = :numero))
          and (:tousEtats = true or t.etat in :etats)
          and (:medecinId is null or t.medecin.id = :medecinId)
          and t.dateCreation >= :depuis
        order by case when t.numero = :numero then 0 else 1 end
        """)
    Page<Ticket> rechercherFiltre(String motif, Long numero, boolean tousEtats, java.util.Collection<String> etats, Long medecinId,
                                  java.util.Date depuis, Pageable page);

    @Query("select t.etat, count(t) from Ticket t where t.dateCreation >= :depuis group by t.etat")
    List<Object[]> compterParEtatDepuis(java.util.Date depuis);

    /** Pour chaque médecin qui a déjà pris ce patient en charge : [id du médecin, nombre de visites, dernière visite]. */
    @Query("select t.medecin.id, count(t), max(t.dateCreation) from Ticket t where t.patient.id = :patientId and t.medecin is not null group by t.medecin.id")
    List<Object[]> visitesParMedecin(Long patientId);

    @Query("select count(t) from Ticket t where t.medecin.id = :medecinId and t.etat in :etats and t.dateCreation >= :depuis")
    long compterDuMedecin(Long medecinId, java.util.Collection<String> etats, java.util.Date depuis);

    /** Les patients qui attendent, premier arrivé, premier servi : ceux qui ont demandé ce médecin et ceux qui n'ont demandé personne. */
    @Query("""
        select t.id from Ticket t left join t.medecinDemande m
        where t.etat = :etat and t.patient is not null and t.dateCreation >= :depuis and (m is null or m.id = :medecinId) order by t.id asc""")
    List<Long> enAttentePour(Long medecinId, String etat, java.util.Date depuis, Pageable page);

    @Query("select t.medecin.id, count(t) from Ticket t where t.medecin is not null and t.etat in :etats and t.dateCreation >= :depuis group by t.medecin.id")
    List<Object[]> enChargeParMedecin(java.util.Collection<String> etats, java.util.Date depuis);

    @Query("select t.medecinDemande.id, count(t) from Ticket t where t.medecinDemande is not null and t.etat = :etat and t.dateCreation >= :depuis group by t.medecinDemande.id")
    List<Object[]> enAttenteParMedecin(String etat, java.util.Date depuis);

    long countByEtatAndPatientIsNotNullAndDateCreationGreaterThanEqual(String etat, java.util.Date depuis);

    @Query("select t from Ticket t join fetch t.patient left join fetch t.motifConsultation where t.id in :ids")
    List<Ticket> avecPatient(@org.springframework.data.repository.query.Param("ids") java.util.Collection<Long> ids);

    /** Visites avec patient, pas encore soldées, depuis la date donnée : file des impayés de la caisse. */
    @Query("""
            select t from Ticket t join fetch t.patient p left join fetch t.motifConsultation
            where t.estPaye = false and t.dateCreation >= :depuis and (:patient is null or p.id = :patient) order by t.id asc""")
    List<Ticket> nonSoldeesDepuis(@org.springframework.data.repository.query.Param("depuis") java.util.Date depuis,
                                  @org.springframework.data.repository.query.Param("patient") Long patient);

    boolean existsByMotifConsultation_Id(int id);
}
