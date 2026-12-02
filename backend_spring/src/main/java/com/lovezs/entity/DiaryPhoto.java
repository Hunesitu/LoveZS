package com.lovezs.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** Django ManyToMany through-table (unique on diary_id + photo_id). */
@Entity
@Table(name = "lovezs_diaryphoto")
@Getter
@Setter
@NoArgsConstructor
public class DiaryPhoto {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "diary_id", nullable = false)
    private Long diaryId;

    @Column(name = "photo_id", nullable = false)
    private Long photoId;

    @Column(name = "attached_at", nullable = false, updatable = false)
    private Instant attachedAt;

    @Column(name = "position", nullable = false)
    private Integer position = 0;
}
