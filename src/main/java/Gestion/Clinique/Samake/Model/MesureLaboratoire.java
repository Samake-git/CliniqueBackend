package Gestion.Clinique.Samake.Model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Embedded;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

@Embeddable
public record MesureLaboratoire(
        @Embedded ReferenceLaboratoire reference,
        @Column(length = 2000, nullable = false) String valeur,
        @Column(length = 255) String commentaire,
        @Enumerated(EnumType.STRING) ReferenceLaboratoire.Classement classement) {}
