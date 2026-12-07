package com.winwin.data.transform;

import java.util.Locale;

import org.springframework.stereotype.Service;

@Service
public class TransformService {

    public String transform(String text) {
        int[] codePoints = text.codePoints().toArray();
        StringBuilder reversed = new StringBuilder();
        for (int index = codePoints.length - 1; index >= 0; index--) {
            reversed.appendCodePoint(codePoints[index]);
        }
        return reversed.toString().toUpperCase(Locale.ROOT);
    }
}
