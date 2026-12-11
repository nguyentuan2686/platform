package dev.platform.findsvc.adapter.in.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.platform.findsvc.adapter.out.catalog.ProvinceCatalogJson;
import dev.platform.findsvc.domain.place.ProvinceCatalog;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest(CatalogController.class)
@Import({
  dev.platform.starter.web.PlatformWebAutoConfiguration.class,
  CatalogControllerTest.Catalog.class
})
class CatalogControllerTest {

  @TestConfiguration
  static class Catalog {
    @Bean
    ProvinceCatalog catalog() {
      return ProvinceCatalogJson.load(JsonMapper.builder().build());
    }
  }

  @Autowired MockMvc mvc;
  @MockitoBean dev.platform.findsvc.application.port.IdentityPort identity;

  @Test
  void empty_query_lists_new_provinces_without_bearer() throws Exception {
    mvc.perform(get("/find/catalog/provinces?limit=20"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(20));
    mvc.perform(get("/find/catalog/provinces"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(10));
  }

  @Test
  void old_province_query_returns_snake_case_fields() throws Exception {
    mvc.perform(get("/find/catalog/provinces").param("q", "vinh phuc"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].code").value("vinh-phuc"))
        .andExpect(jsonPath("$[0].name").value("Vĩnh Phúc"))
        .andExpect(jsonPath("$[0].new_code").value("phu-tho"))
        .andExpect(jsonPath("$[0].new_name").value("Phú Thọ"))
        .andExpect(jsonPath("$[0].old").value(true));
  }

  @Test
  void limit_is_clamped_to_20_and_at_least_1() throws Exception {
    mvc.perform(get("/find/catalog/provinces?limit=500"))
        .andExpect(jsonPath("$.length()").value(20));
    mvc.perform(get("/find/catalog/provinces?limit=0")).andExpect(jsonPath("$.length()").value(1));
  }
}
