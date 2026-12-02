package Gestion.Clinique.Samake.Model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.time.Instant;

@Embeddable
public record EvenementLaboratoire(String action, Instant date, Long auteurId, @Column(length = 500) String detail) {}
