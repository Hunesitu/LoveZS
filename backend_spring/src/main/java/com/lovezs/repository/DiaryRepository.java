package com.lovezs.repository;

import com.lovezs.entity.Diary;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface DiaryRepository
        extends JpaRepository<Diary, Long>, JpaSpecificationExecutor<Diary> {

    @Query("select distinct d.category from Diary d order by d.category")
    List<String> findDistinctCategories();
}
