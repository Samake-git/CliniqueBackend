package Gestion.Clinique.Samake.Model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Immutable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"analyse_id", "revision"}))
public class RapportLaboratoire extends StructureEntity  {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "analyse_id", nullable = false)
    private int analyseId;
    private int revision;
    private Long patientId;
    /** Numéro de dossier imprimé sur le compte rendu (KY-2026-…), figé avec le reste du rapport. */
    private String numeroDossier;
    private String patient;
    private String examen;
    private Instant preleveLe;
    private Instant recuLe;
    private String codeEchantillon;
    private String natureEchantillon;
    private Long validateurId;
    private String validateur;
    private Instant publieLe;
    @Column(length = 300)
    private String motifRectification;
    @Column(length = 500)
    private String communicationCritique;
    @Column(length = 2000)
    private String texte;
    @Column(length = 2000)
    private String conclusion;
    @Immutable
    @ElementCollection
    @CollectionTable(name = "rapport_laboratoire_mesure", joinColumns = @JoinColumn(name = "rapport_id"))
    @OrderColumn(name = "position")
    private List<MesureLaboratoire> mesures = new ArrayList<>();

    public RapportLaboratoire(Analyse analyse, int revision, Utilisateur auteur, Instant publication,
                              String examen, String motif, String communication, String conclusion) {
        this.analyseId = analyse.getId();
        this.revision = revision;
        this.patientId = analyse.getPatient().getId();
        this.numeroDossier = analyse.getPatient().getNumeroDossier();
        this.patient = nomComplet(analyse.getPatient());
        this.examen = examen;
        this.preleveLe = analyse.getPreleveLe();
        this.recuLe = analyse.getRecuLe();
        this.codeEchantillon = analyse.getCodeEchantillon();
        this.natureEchantillon = analyse.getNatureEchantillon();
        this.validateurId = auteur.getId();
        this.validateur = nomComplet(auteur);
        this.publieLe = publication;
        this.motifRectification = motif;
        this.communicationCritique = communication;
        this.texte = analyse.getBrouillonResultat();
        this.conclusion = conclusion;
        this.mesures.addAll(analyse.getMesures());
    }

    private static String nomComplet(Utilisateur personne) {
        String prenom = personne.getPrenom() == null ? "" : personne.getPrenom();
        String nom = personne.getNom() == null ? "" : personne.getNom();
        return (prenom + " " + nom).strip();
    }
}
