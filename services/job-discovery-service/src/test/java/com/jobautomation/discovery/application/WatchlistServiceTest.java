package com.jobautomation.discovery.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jobautomation.common.web.ApiException;
import com.jobautomation.discovery.api.Dtos.WatchlistCreate;
import com.jobautomation.discovery.domain.Repositories.WatchlistRepository;
import com.jobautomation.discovery.domain.WatchlistCompany;
import com.jobautomation.discovery.sources.BoardFetcher;
import com.jobautomation.discovery.sources.GreenhouseAdapter;
import com.jobautomation.discovery.sources.SourceException;
import com.jobautomation.discovery.sources.SourceRegistry;
import com.jobautomation.discovery.sources.SourceType;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.json.JsonMapper;

class WatchlistServiceTest {

  private static final String BASE = GreenhouseAdapter.DEFAULT_BASE;

  private final WatchlistRepository repository = mock(WatchlistRepository.class);
  private BoardFetcher fetcher = url -> {
    if (url.equals(BASE + "acme/jobs")) return "{\"jobs\":[{\"id\":1,\"title\":\"Engineer\",\"absolute_url\":\"https://x/1\"},{\"id\":2,\"title\":\"Designer\",\"absolute_url\":\"https://x/2\"}]}".getBytes(StandardCharsets.UTF_8);
    if (url.contains("down")) throw new SourceException(SourceException.Kind.UNAVAILABLE, "The board answered HTTP 503");
    throw new SourceException(SourceException.Kind.NOT_FOUND, "The board was not found (HTTP 404)");
  };

  private WatchlistService service() {
    JsonMapper json = JsonMapper.builder().build();
    return new WatchlistService(repository, mock(com.jobautomation.discovery.domain.Repositories.JobRepository.class), new SourceRegistry(new GreenhouseAdapter(fetcher, json, BASE), fetcher, json, "https://l/", "https://le/", com.jobautomation.discovery.sources.WorkdayAdapter.DEFAULT_HOST_TEMPLATE, "India", 100, java.time.Duration.ZERO));
  }

  private static WatchlistCreate request(String url, SourceType type, String token, String name) {
    return new WatchlistCreate(url, type, token, name, null, null);
  }

  @Test
  void addsACompanyAfterItsBoardAnsweredAndRemembersHowManyJobsItHas() {
    when(repository.save(any(WatchlistCompany.class))).thenAnswer(i -> i.getArgument(0));
    var entry = service().create("u1", request(null, SourceType.GREENHOUSE, "acme", "Acme Corp"));
    assertThat(entry.name()).isEqualTo("Acme Corp");
    assertThat(entry.lastJobCount()).isEqualTo(2);
    assertThat(entry.lastStatus()).isEqualTo("OK");
    assertThat(entry.enabled()).isTrue();
  }

  @Test
  void acceptsThePastedAddressOfTheCareersPageAndUsesTheBoardNameWhenNoNameIsGiven() {
    when(repository.save(any(WatchlistCompany.class))).thenAnswer(i -> i.getArgument(0));
    var entry = service().create("u1", request("https://boards.greenhouse.io/acme/jobs/55", null, null, null));
    assertThat(entry.sourceType()).isEqualTo(SourceType.GREENHOUSE);
    assertThat(entry.boardToken()).isEqualTo("acme");
    assertThat(entry.name()).isEqualTo("acme");
  }

  @Test
  void aBoardThatDoesNotExistIsRefusedWithAnExplanationAndNothingIsSaved() {
    assertThatThrownBy(() -> service().create("u1", request(null, SourceType.GREENHOUSE, "nosuchboard", null)))
        .isInstanceOfSatisfying(ApiException.class, e -> {
          assertThat(e.getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
          assertThat(e.getCode()).isEqualTo("BOARD_NOT_FOUND");
        });
    verify(repository, never()).save(any());
  }

  @Test
  void aBoardThatCannotBeReachedRightNowIsADifferentErrorFromOneThatDoesNotExist() {
    assertThatThrownBy(() -> service().create("u1", request(null, SourceType.GREENHOUSE, "down", null)))
        .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("SOURCE_UNAVAILABLE"));
  }

  @Test
  void duplicatesAndBadInputAreRefusedBeforeAnyNetworkCall() {
    when(repository.existsByUserIdAndSourceTypeAndBoardToken("u1", SourceType.GREENHOUSE, "acme")).thenReturn(true);
    assertThatThrownBy(() -> service().create("u1", request(null, SourceType.GREENHOUSE, "acme", null)))
        .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("DUPLICATE_WATCHLIST_ENTRY"));

    for (WatchlistCreate bad : new WatchlistCreate[] {
      request(null, null, null, null),
      request(null, SourceType.GREENHOUSE, "../secret", null),
      request(null, SourceType.GREENHOUSE, "a b", null),
      request("https://www.linkedin.com/jobs", null, null, null),
    }) {
      assertThatThrownBy(() -> service().create("u1", bad)).isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("VALIDATION_FAILED"));
    }
  }
}
