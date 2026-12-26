package com.jobautomation.discovery.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jobautomation.common.web.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;

class JobQueryServiceTest {

  @Test
  void sortDefaultsToNewestFirstAndAlwaysEndsWithTheIdSoPagesAreStable() {
    Sort s = JobQueryService.parseSort(null);
    assertThat(s.getOrderFor("firstSeenAt").getDirection()).isEqualTo(Sort.Direction.DESC);
    assertThat(s.getOrderFor("id")).isNotNull();
  }

  @Test
  void sortAcceptsOnlyKnownFields() {
    assertThat(JobQueryService.parseSort("title,asc").getOrderFor("title").getDirection()).isEqualTo(Sort.Direction.ASC);
    assertThat(JobQueryService.parseSort("companyName,desc").getOrderFor("companyName").getDirection()).isEqualTo(Sort.Direction.DESC);
    assertThatThrownBy(() -> JobQueryService.parseSort("password,asc")).isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> JobQueryService.parseSort("descriptionText")).isInstanceOf(ApiException.class);
  }
}
