package Gestion.Clinique.Samake.Repository;



import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.Model.RoleType;
import Gestion.Clinique.Samake.Model.Utilisateur;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;


public interface UtilisateurRepository extends JpaRepository<Utilisateur, Long> {

    Optional<Utilisateur> findById(Long id);
    Optional<Utilisateur> findByEmail(String Email);
    List<Utilisateur> findByRoleType(RoleType roleType);

    Optional<Utilisateur> findByUsername(String Username);

    boolean existsByEmail(String email);

    boolean existsByUsername(String username);
    boolean existsByUsernameAndIdNot(String username, Long id);

    List<Utilisateur> findAllByRoleType(Optional<RoleType> patientRole);

    /**
     * Patients de la structure, une page à la fois, filtrés par nom, téléphone, e-mail ou nº de dossier. Le nº de dossier est dans
     * une autre table : {@code dossier} n'est vrai que si la recherche contient un chiffre, un nom ne la fait pas relire.
     */
    @Query("""
        select u from Utilisateur u where u.roleType.nom = 'PATIENT' and (:motif = '%%'
          or lower(concat(coalesce(u.prenom, ''), ' ', coalesce(u.nom, ''), ' ', coalesce(u.phone, ''), ' ',
                          coalesce(u.email, ''), ' ', cast(u.id as string))) like :motif escape '\\'
          or (:dossier = true and u.id in (select p.id from Patient p where lower(coalesce(p.numeroDossier, '')) like :motif escape '\\')))
        """)
    Page<Utilisateur> rechercherPatients(String motif, boolean dossier, Pageable page);

    /** Comptes du personnel (patients exclus), une page à la fois, filtrés par nom, e-mail, rôle ou département. */
    @Query("""
        select u from Utilisateur u left join u.roleType r left join u.departement d
        where type(u) <> Patient and (r is null or r.nom <> 'PATIENT') and (:motif = '%%'
          or lower(concat(coalesce(u.prenom, ''), ' ', coalesce(u.nom, ''), ' ', coalesce(u.email, ''), ' ',
                          coalesce(r.nom, ''), ' ', coalesce(d.nom, ''))) like :motif escape '\\')
        """)
    Page<Utilisateur> rechercherPersonnel(String motif, Pageable page);

    /** Tout le personnel avec ses droits, en une seule requête (listes de médecins). */
    @Query("""
        select distinct u from Utilisateur u join fetch u.roleType r left join fetch u.departement left join fetch u.droitsEnregistres
        where type(u) <> Patient and r.nom <> 'PATIENT'""")
    List<Utilisateur> personnelAvecDroits();

    /** Verrou d'une ligne le temps d'une transaction : deux rendez-vous ne se prennent pas en même temps chez le même médecin. */
    @Query(value = "select id from utilisateur where id = :id for update", nativeQuery = true)
    Long verrouiller(Long id);
}
