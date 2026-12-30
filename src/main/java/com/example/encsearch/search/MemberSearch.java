package com.example.encsearch.search;

import com.example.encsearch.member.Member;
import java.util.List;

public interface MemberSearch {

    List<Member> findPage(List<BirthRange> ranges, int pageSize, long offset);

    long count(List<BirthRange> ranges);
}
