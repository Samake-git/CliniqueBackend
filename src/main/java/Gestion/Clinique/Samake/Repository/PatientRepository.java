package Gestion.Clinique.Samake.Repository;


import Gestion.Clinique.Samake.Model.Patient;
import Gestion.Clinique.Samake.DTO.PatientAccueil;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface PatientRepository extends JpaRepository<Patient, Long> {
    Optional<Patient> findByEmail(String Email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Patient> findForUpdateById(Long id);

    @Query("""
            select new Gestion.Clinique.Samake.DTO.PatientAccueil(p.id, p.nom, p.prenom, p.phone, p.numeroDossier, p.sexe,
                p.dateNaissance, p.dateNaissanceEstimee, p.age)
            from Patient p
            where (p.status is null or p.status <> Gestion.Clinique.Samake.Model.StatusCompte.DESACTIVE)
              and (locate(:terme, lower(concat(coalesce(p.nom, ''), ' ', coalesce(p.prenom, '')))) > 0
                or locate(:terme, lower(concat(coalesce(p.prenom, ''), ' ', coalesce(p.nom, '')))) > 0
                or locate(:terme, coalesce(p.phone, '')) > 0
                or locate(:terme, lower(coalesce(p.numeroDossier, ''))) > 0)
            order by p.nom, p.prenom, p.id
            """)
    List<PatientAccueil> rechercherPourAccueil(String terme, Pageable page);

    /** Répertoire de l'accueil (fiches actives, champs d'identification seulement) : gardé sur le poste pour les coupures. */
    @Query("""
            select new Gestion.Clinique.Samake.DTO.PatientAccueil(p.id, p.nom, p.prenom, p.phone, p.numeroDossier, p.sexe,
                p.dateNaissance, p.dateNaissanceEstimee, p.age)
            from Patient p
            where (p.status is null or p.status <> Gestion.Clinique.Samake.Model.StatusCompte.DESACTIVE)
            order by p.id desc
            """)
    List<PatientAccueil> repertoireAccueil(Pageable page);

    /** Patients de même nom et prénom (casse ignorée) : sert à repérer un doublon avant la création d'une fiche. */
    @Query("select p from Patient p where lower(trim(p.nom)) = lower(trim(:nom)) and lower(trim(p.prenom)) = lower(trim(:prenom))")
    List<Patient> memeNomPrenom(@org.springframework.data.repository.query.Param("nom") String nom,
                                @org.springframework.data.repository.query.Param("prenom") String prenom);
}
