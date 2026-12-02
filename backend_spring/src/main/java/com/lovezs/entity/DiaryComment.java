package com.lovezs.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "lovezs_diarycomment")
@Getter
@Setter
@NoArgsConstructor
public class DiaryComment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "diary_id", nullable = false)
    private Long diaryId;

    @Column(name = "parent_id")
    private Long parentId;

    @Column(name = "content", columnDefinition = "text", nullable = false)
    private String content;

    @Column(name = "created_by_id", nullable = false)
    private Integer createdById;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
