package com.example.encsearch.search;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.encsearch.member.Member;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(MemberSearchController.class)
class MemberSearchControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PgcryptoSearch pgcryptoSearch;

    @MockitoBean
    private InMemorySearch inMemorySearch;

    @MockitoBean
    private OffsetChunkSearch offsetChunkSearch;

    @MockitoBean
    private KeysetChunkSearch keysetChunkSearch;

    @MockitoBean
    private BlindIndexSearch blindIndexSearch;

    @Test
    void 페이지_번호와_크기로_건너뛸_인원을_계산한다() throws Exception {
        given(pgcryptoSearch.findPage(argThat(ranges -> ranges != null && ranges.size() == 1), eq(100), eq(200L)))
                .willReturn(List.of(new Member(7, "회원7", LocalDate.of(1984, 3, 2))));

        mockMvc.perform(get("/pgcrypto/members?ageGroups=FORTIES&page=3&size=100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(7))
                .andExpect(jsonPath("$[0].birthDate").value("1984-03-02"));
    }

    @Test
    void 같은_연령대를_두_번_골라도_한_번만_검색한다() throws Exception {
        given(pgcryptoSearch.count(argThat(ranges -> ranges != null && ranges.size() == 2))).willReturn(3L);

        mockMvc.perform(get("/pgcrypto/members/count?ageGroups=TWENTIES,FORTIES,TWENTIES"))
                .andExpect(status().isOk())
                .andExpect(content().string("3"));
    }

    @Test
    void 주소에_적은_방식으로_검색한다() throws Exception {
        given(inMemorySearch.count(argThat(ranges -> ranges != null && ranges.size() == 1))).willReturn(5L);

        mockMvc.perform(get("/memory/members/count?ageGroups=FORTIES"))
                .andExpect(status().isOk())
                .andExpect(content().string("5"));
        verifyNoInteractions(pgcryptoSearch);
    }

    @Test
    void 없는_방식은_404를_돌려준다() throws Exception {
        mockMvc.perform(get("/unknown/members?ageGroups=FORTIES")).andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/pgcrypto/members",
            "/pgcrypto/members?ageGroups=",
            "/pgcrypto/members?ageGroups=UNKNOWN",
            "/pgcrypto/members?ageGroups=FORTIES&page=0",
            "/pgcrypto/members?ageGroups=FORTIES&page=-1",
            "/pgcrypto/members?ageGroups=FORTIES&size=0",
            "/pgcrypto/members?ageGroups=FORTIES&size=1001",
            "/pgcrypto/members/count?ageGroups="})
    void 잘못된_요청은_검색하지_않고_400을_돌려준다(String url) throws Exception {
        mockMvc.perform(get(url)).andExpect(status().isBadRequest());
        verifyNoInteractions(pgcryptoSearch, inMemorySearch);
    }
}
