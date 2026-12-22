package com.baylorgenetics.agentic.mcp;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

public class TableTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    public void serializesColumnsAndRowsIncludingNullCells() throws Exception {
        Table t = Table.of(
                List.of("name", "n"),
                List.of(List.<Object>of("a", 1), Arrays.asList("b", null)));
        assertEquals("{\"columns\":[\"name\",\"n\"],\"rows\":[[\"a\",1],[\"b\",null]]}",
                mapper.writeValueAsString(t));
    }

    @Test
    public void rowsAreDefensivelyCopied() {
        List<List<Object>> rows = new ArrayList<>();
        List<Object> row = new ArrayList<>();
        row.add("x");
        rows.add(row);
        Table t = Table.of(List.of("c"), rows);
        row.add("y");
        assertEquals(1, t.rows().get(0).size());
    }

    @Test(expected = UnsupportedOperationException.class)
    public void columnsAreImmutable() {
        Table t = Table.of(List.of("c"), List.of());
        t.columns().add("z");
    }
}
