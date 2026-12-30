package com.baylorgenetics.core.perf;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.SneakyThrows;
import org.junit.Test;

public class StackAwareStopWatchTest {

    @Test
    @SneakyThrows
    public void timeStuff() {
        ObjectMapper mapper = new ObjectMapper();

        StackAwareStopWatch.timeOperation(this.getClass(),"doA",()->{
            doA();
        });
        String jsonString = mapper.writerWithDefaultPrettyPrinter().writeValueAsString(StackAwareStopWatch.getRootNode());
        System.out.println(jsonString);
    }

    @SneakyThrows
    private void doA() {
        Thread.sleep(1000);
        for ( int  i=0; i<10;i++) {
            int finalI = i;
            StackAwareStopWatch.timeOperation(this.getClass(),"doB",()->{
                doB(finalI);
            });
        }
    }

    @SneakyThrows
    private void doB(int i)  {
        Thread.sleep(i*10);
    }
}
