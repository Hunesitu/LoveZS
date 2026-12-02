package com.lovezs.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "lovezs_countdown")
@Getter
@Setter
@NoArgsConstructor
public class Countdown {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "title", length = 50, nullable = false)
    private String title;

    @Column(name = "description", length = 200, nullable = false)
    private String description = "";

    @Column(name = "target_date", nullable = false)
    private LocalDate targetDate;

    @Column(name = "type", length = 20, nullable = false)
    private String type = "other";

    @Column(name = "direction", length = 20, nullable = false)
    private String direction = "countup";

    @Column(name = "is_recurring", nullable = false)
    private Boolean isRecurring = false;

    /** Django stores '' (not NULL) when recurring is disabled. */
    @Column(name = "recurring_type", length = 20, nullable = false)
    private String recurringType = "";

    @Column(name = "recurring_month")
    private Integer recurringMonth;

    @Column(name = "recurring_day")
    private Integer recurringDay;

    @Column(name = "created_by_id")
    private Integer createdById;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
