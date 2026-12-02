package Gestion.Clinique.Samake.Model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"analyse_id", "revision"}))
public class SuiviCritique extends StructureEntity  {
    public enum Canal { TELEPHONE, EN_PERSONNE, MESSAGERIE_SECURISEE }
    public enum Issue { SANS_REPONSE, TRANSMIS_SANS_CONFIRMATION, RECEPTION_CONFIRMEE }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "analyse_id", nullable = false)
    private int analyseId;
    private int revision;
    private Instant ouvertLe;
    private Instant confirmeLe;
    @ElementCollection
    @CollectionTable(name = "suivi_critique_contact", joinColumns = @JoinColumn(name = "suivi_id"))
    @OrderColumn(name = "position")
    private List<Contact> contacts = new ArrayList<>();

    public SuiviCritique(int analyseId, int revision, Instant ouvertLe) {
        this.analyseId = analyseId;
        this.revision = revision;
        this.ouvertLe = ouvertLe;
    }

    public void ajouter(Contact contact) {
        contacts.add(contact);
        if (contact.getIssue() == Issue.RECEPTION_CONFIRMEE) confirmeLe = contact.getDate();
    }

    @Embeddable
    @Getter
    @NoArgsConstructor(access = AccessLevel.PROTECTED)
    public static class Contact {
        @Column(length = 36)
        private String reference;
        private Instant date;
        private Long auteurId;
        @Column(length = 120)
        private String destinataire;
        @Enumerated(EnumType.STRING)
        private Canal canal;
        @Enumerated(EnumType.STRING)
        private Issue issue;
        @Column(length = 500)
        private String note;

        public Contact(String reference, Instant date, Long auteurId, String destinataire, Canal canal, Issue issue, String note) {
            this.reference = reference;
            this.date = date;
            this.auteurId = auteurId;
            this.destinataire = destinataire;
            this.canal = canal;
            this.issue = issue;
            this.note = note;
        }
    }
}
