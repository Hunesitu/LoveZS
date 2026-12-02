package com.lovezs.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;

@Entity
@Table(name = "lovezs_photo")
@Getter
@Setter
@NoArgsConstructor
public class Photo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "filename", length = 255, nullable = false)
    private String filename;

    @Column(name = "original_name", length = 255, nullable = false)
    private String originalName;

    @Column(name = "path", length = 500, nullable = false)
    private String path;

    @Column(name = "url", length = 500, nullable = false)
    private String url;

    @Column(name = "size", nullable = false)
    private Long size;

    @Column(name = "mimetype", length = 100, nullable = false)
    private String mimetype;

    @Column(name = "album_id", nullable = false)
    private Long albumId;

    @Column(name = "description", length = 200, nullable = false)
    private String description = "";

    /** Django JSONField -> PostgreSQL jsonb. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "location", columnDefinition = "jsonb")
    private Map<String, Object> location;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "exif", columnDefinition = "jsonb")
    private Map<String, Object> exif;

    @Column(name = "compressed_url", length = 500, nullable = false)
    private String compressedUrl = "";

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "created_by_id")
    private Integer createdById;
}
