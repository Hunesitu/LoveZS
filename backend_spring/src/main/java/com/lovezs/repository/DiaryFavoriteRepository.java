package com.lovezs.repository;

import com.lovezs.entity.DiaryFavorite;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DiaryFavoriteRepository extends JpaRepository<DiaryFavorite, Long> {

    boolean existsByUserIdAndDiaryId(Integer userId, Long diaryId);

    void deleteByUserIdAndDiaryId(Integer userId, Long diaryId);
}
