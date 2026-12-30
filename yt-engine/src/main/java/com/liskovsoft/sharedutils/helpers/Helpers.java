package com.liskovsoft.sharedutils.helpers;

import android.content.Context;
import android.os.Build;
import android.os.Build.VERSION;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.liskovsoft.sharedutils.mylogger.Log;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The parts of the engine's Helpers (SharedModules, MIT) that YouTube uses on a computer: no Android screens or packages. */
public final class Helpers {
    private static final String TAG = Helpers.class.getSimpleName();
    private static final String ARRAY_DELIM = "%AR%";
    private static final String DATA_DELIM = "%OB%";
    private static final String PAIR_DELIM = "%PR%";
    private static final Pattern URL_PREFIX = Pattern.compile("^[a-z.]+://.+$");
    // NEWTUBE(perf): String.matches() and String.split(regex) compile a fresh ICU pattern on EVERY
    // call, and these helpers run thousands of times on the launch path (every pref restore, the
    // 300-entry watch-state history, pinned sections, the feed snapshot). A Pixel 9 sampling trace
    // of a cold start spent ~58 ms of main thread in PatternNative.compileImpl, almost all of it from
    // parseInt/parseLong/parseFloat/split. Same regexes, compiled once; Pattern is immutable and
    // thread-safe, a Matcher is created per call exactly as String.matches() does.
    private static final Pattern NUMERIC_PATTERN = Pattern.compile("^[-+]?\\d*\\.?\\d+$");
    private static final Pattern INTEGER_PATTERN = Pattern.compile("^[-+]?\\d+$");
    private static final Pattern HAS_WORDS_PATTERN = Pattern.compile("^.*[^\\d\\W]+.*$");
    /** Quoted-delimiter patterns for {@link #split(String, String)}; callers use a handful of constants. */
    private static final Map<String, Pattern> SPLIT_PATTERNS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final int SPLIT_PATTERNS_MAX = 64;
    private static Random sRandom;
    public static final String NON_BREAKING_SPACE = "\u00A0";

    public static <T> T[] appendArray(T[] first, T[] second) {
        T[] result = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, result, first.length, second.length);

        return result;
    }

    public static String getDeviceName() {
        return String.format("%s (%s)", Build.MODEL, Build.PRODUCT);
    }

    /**
     * Source: https://stackoverflow.com/questions/16704597/how-do-you-get-the-user-defined-device-name-in-android
     */
    public static String getUserDeviceName(Context context) { return "Stream Goat (computer)"; }







    public static String getAndroidVersion() {
        String release = Build.VERSION.RELEASE;
        int sdkVersion = Build.VERSION.SDK_INT;
        return release + " (" + sdkVersion +")";
    }

    public static int getDeviceDpi(Context context) { return 320; }

    public static String getCurrentTime() {
        return new SimpleDateFormat("yyyy.MM.dd HH:mm:ss", Locale.US).format(new Date());
    }

    public static String toString(Throwable ex) {
        if (ex instanceof IllegalStateException &&
                ex.getCause() != null) {
            ex = ex.getCause();
        }

        String message = ex.getMessage();

        if (message == null || message.isEmpty()) {
            StringWriter errors = new StringWriter();
            ex.printStackTrace(new PrintWriter(errors));
            message = errors.toString();
        }

        return String.format("%s: %s", ex.getClass().getCanonicalName(), message);
    }

    public static String toString(InputStream content) {
        return FileHelpers.toString(content);
    }



    public static String toString(Object obj) {
        if (obj == null) {
            return null;
        }

        return obj.toString();
    }

    public static String toString(float num) {
        if (num % 1.0 != 0) {
            return String.valueOf(num);
        } else {
            return String.valueOf((int) num);
        }
    }

    public static InputStream toStream(String content) {
        return FileHelpers.toStream(content);
    }

    public static String runMultiMatcher(String input, String... patterns) {
        if (input == null) {
            return null;
        }

        Pattern regex;
        Matcher matcher;
        String result = null;
        for (String pattern : patterns) {
            regex = Pattern.compile(pattern);
            matcher = regex.matcher(input);

            if (matcher.find()) {
                result = matcher.group(matcher.groupCount()); // get last group
                break;
            }
        }

        return result;
    }

    public static String runMultiMatcher(String input, Pattern... patterns) {
        if (input == null) {
            return null;
        }

        String result = null;
        for (Pattern pattern : patterns) {
            Matcher matcher = pattern.matcher(input);

            if (matcher.find()) {
                result = matcher.group(matcher.groupCount()); // get last group
                break;
            }
        }

        return result;
    }

    /**
     * Any number, e.g. -1.0, 15
     */
    public static boolean isNumeric(String s) {
        return s != null && NUMERIC_PATTERN.matcher(s).matches();
    }

    public static boolean isInteger(String s) {
        return s != null && INTEGER_PATTERN.matcher(s).matches();
    }

    public static boolean hasWords(String s) {
        return s != null && HAS_WORDS_PATTERN.matcher(s).matches();
    }

    public static String findFirst(String input, Pattern pattern) {
        String regExpVal = null;

        Matcher matcher = pattern.matcher(input);
        if (matcher.find()) {
            if (matcher.groupCount() >= 1) {
                regExpVal = matcher.group(1);
            } else {
                regExpVal = matcher.group(0); // all match
            }
        }

        return regExpVal;
    }

    public static boolean matchAll(String input, Pattern... patterns) {
        for (Pattern pattern : patterns) {
            Matcher matcher = pattern.matcher(input);
            if (!matcher.find()) {
                return false;
            }
        }

        return true;
    }

    public static boolean matchAll(String input, String... regex) {
        for (String reg : regex) {
            Pattern pattern = Pattern.compile(reg);
            Matcher matcher = pattern.matcher(input);
            if (!matcher.find()) {
                return false;
            }
        }

        return true;
    }

    public static boolean equalsAny(Integer orig, Integer... arr) {
        return equalsAny(orig, (Object[]) arr);
    }

    public static boolean equalsAny(String orig, String... arr) {
        return equalsAny(orig, (Object[]) arr);
    }

    public static boolean equalsAny(Object orig, Object... arr) {
        if (arr == null) {
            return false;
        }

        for (Object item : arr) {
            if (equals(orig, item)) {
                return true;
            }
        }

        return false;
    }

    public static boolean equalsAny(int orig, int... arr) {
        if (arr == null) {
            return false;
        }

        for (int item : arr) {
            if (orig == item) {
                return true;
            }
        }

        return false;
    }

    public static boolean equals(Object first, Object second) {
        if (first == null && second == null) {
            return true;
        }

        if (first == null || second == null) {
            return false;
        }

        return first.equals(second);
    }

    public static boolean contains(String first, String second) {
        if (first == null && second == null) {
            return true;
        }

        if (first == null || second == null) {
            return false;
        }

        first = normalize(first);
        second = normalize(second);
        
        return first.contains(second);
    }

    public static boolean startsWith(String word, String prefix) {
        if (word == null && prefix == null) {
            return true;
        }

        if (word == null || prefix == null) {
            return false;
        }

        word = normalize(word);
        prefix = normalize(prefix);

        return word.startsWith(prefix);
    }

    public static boolean startsWithAny(String word, String... prefixes) {
        if (word == null || prefixes == null) {
            return false;
        }

        for (String prefix : prefixes) {
            if (startsWith(word, prefix)) {
                return true;
            }
        }

        return false;
    }

    public static boolean isDash(String id) {
        if (!Helpers.isNumeric(id)) {
            return false;
        }

        int maxRegularITag = 50;
        int itag = Integer.parseInt(id);

        return itag > maxRegularITag;
    }

    public static BufferedReader exec(String... params) throws IOException {
        Process process = Runtime.getRuntime().exec(params);
        return new BufferedReader(new InputStreamReader(process.getInputStream()));
    }





    public static boolean isValidUrl(String url) {
        if (url == null || url.isEmpty()) {
            return false;
        }

        Matcher m = URL_PREFIX.matcher(url);
        return m.matches();
    }

    public static String replace(String content, Pattern oldVal, String newVal) {
        if (content == null) {
            return null;
        }

        return oldVal.matcher(content).replaceFirst(newVal);
    }

    public static int parseInt(String numString) {
        return parseInt(numString, -1);
    }

    public static int parseInt(String numString, int defaultValue) {
        if (!isInteger(numString)) {
            return defaultValue;
        }

        try {
            return Integer.parseInt(numString);
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    public static long parseLong(String numString) {
        return parseLong(numString, -1);
    }

    public static long parseLong(String numString, long defaultValue) {
        if (!isInteger(numString)) {
            return defaultValue;
        }

        return Long.parseLong(numString);
    }

    public static float parseFloat(String numString) {
        return parseFloat(numString, -1);
    }

    public static float parseFloat(String numString, float defaultValue) {
        if (!isNumeric(numString)) {
            return defaultValue;
        }

        return Float.parseFloat(numString);
    }

    public static boolean parseBoolean(String boolString) {
        return Boolean.parseBoolean(boolString);
    }

    public static String parseStr(String str) {
        if (str == null || str.equals("null")) {
            return null;
        }

        return str;
    }

    public static int parseInt(String[] arr, int index) {
        return parseInt(arr, index, 0);
    }

    public static int parseInt(String[] arr, int index, int defaultValue) {
        if (arr == null || arr.length <= index || index < 0) {
            return defaultValue;
        }

        return parseInt(arr[index], defaultValue);
    }

    public static long parseLong(String[] arr, int index) {
        return parseLong(arr, index, 0);
    }

    public static long parseLong(String[] arr, int index, long defaultValue) {
        if (arr == null || arr.length <= index || index < 0) {
            return defaultValue;
        }

        return parseLong(arr[index], defaultValue);
    }

    @Nullable
    public static String parseStr(String[] arr, int index) {
        return parseStr(arr, index, null);
    }

    public static String parseStr(String[] arr, int index, String defaultValue) {
        if (arr == null || arr.length <= index || index < 0) {
            return defaultValue;
        }

        String result = parseStr(arr[index]);
        return result != null ? result : defaultValue;
    }

    public static boolean parseBoolean(String[] arr, int index) {
        return parseBoolean(arr, index, false);
    }

    public static boolean parseBoolean(String[] arr, int index, boolean defaultValue) {
        if (arr == null || arr.length <= index || index < 0) {
            return defaultValue;
        }

        return parseBoolean(arr[index]);
    }

    public static float parseFloat(String[] arr, int index) {
        return parseFloat(arr, index, 0);
    }

    public static float parseFloat(String[] arr, int index, float defaultValue) {
        if (arr == null || arr.length <= index || index < 0) {
            return defaultValue;
        }

        return parseFloat(arr[index], defaultValue);
    }

    @NonNull
    public static List<String> parseStrList(String[] arr, int index) {
        return parseList(arr, index, Helpers::parseStr);
    }

    public interface Parser<T> {
        @Nullable T parse(String spec);
    }

    public static <T> List<T> parseList(String[] arr, int index, String delim, Parser<T> itemParser) {
        return parseList(delim, parseStr(arr, index), itemParser);
    }

    public static <T> List<T> parseList(String delim, String data, Parser<T> itemParser) {
        List<T> result = new ArrayList<>();

        if (data != null) {
            String[] listArr = split(data, delim);

            for (String item : listArr) {
                T parsed = itemParser.parse(item);
                if (parsed != null) {
                    result.add(parsed);
                }
            }
        }

        return result;
    }

    @NonNull
    public static <T> List<T> parseList(String[] arr, int index, Parser<T> itemParser) {
        return parseList(ARRAY_DELIM, parseStr(arr, index), itemParser);
    }

    public static <T> T parseItem(String[] arr, int index, Parser<T> parser) {
        return parseItem(arr, index, parser, null);
    }

    public static <T> T parseItem(String[] arr, int index, Parser<T> parser, T defaultValue) {
        if (arr == null || arr.length <= index || index < 0) {
            return defaultValue;
        }

        T result = parser.parse(arr[index]);
        return result != null ? result : defaultValue;
    }

    public static String[] splitArray(String arr) {
        return split(arr, ARRAY_DELIM);
    }

    public static String mergeArray(Object... items) {
        return merge(ARRAY_DELIM, items);
    }

    public static <T> String mergeList(Collection<T> list) {
        return merge(ARRAY_DELIM, list.toArray());
    }

    public static <T> String mergeList(String delim, Collection<T> list) {
        return merge(delim, list.toArray());
    }

    public static <T, K> String mergeMap(Map<T, K> map) {
        List<String> pairs = new ArrayList<>();
        for (Entry<T, K> pair : map.entrySet()) {
            //pairs.add(String.format("%s|%s", pair.getKey(), pair.getValue()));
            pairs.add(merge(PAIR_DELIM, pair.getKey(), pair.getValue()));
        }

        return mergeList(pairs);
    }

    public static String[] splitData(String data) {
        return split(data, DATA_DELIM);
    }

    public static String mergeData(Object... items) {
        return merge(DATA_DELIM, items);
    }

    public static String[] split(String data, String delim) {
        if (data == null) {
            return null;
        }

        // NOTE: empty array/object represented by space
        if (data.trim().isEmpty()) {
            return new String[]{};
        }

        // NEWTUBE(perf): String.split(regex) == Pattern.compile(regex).split(this, 0); only the
        // compile is cached (see SPLIT_PATTERNS), so the result is identical.
        return splitPattern(delim).split(data);
    }

    private static Pattern splitPattern(String delim) {
        Pattern pattern = SPLIT_PATTERNS.get(delim);
        if (pattern == null) {
            pattern = Pattern.compile(Pattern.quote(delim));
            if (SPLIT_PATTERNS.size() < SPLIT_PATTERNS_MAX) {
                SPLIT_PATTERNS.put(delim, pattern);
            }
        }
        return pattern;
    }

    public static String merge(String delim, Object... params) {
        if (params == null) {
            return null;
        }

        if (params.length == 0) {
            return " "; // NOTE: empty array/object represented by space
        }

        StringBuilder sb = new StringBuilder();

        for (Object param : params) {
            if (sb.length() != 0) {
                sb.append(delim);
            }

            if (param instanceof Collection) {
                param = mergeList((Collection<?>) param);
            } else if (param instanceof Map) {
                param = mergeMap((Map<?, ?>) param);
            }

            sb.append(param);
        }

        return sb.toString();
    }

    public static String combineItems(String divider, Object... items) {
        StringBuilder result = new StringBuilder();

        if (items != null) {
            for (Object item : items) {
                if (item == null) {
                    continue;
                }

                String strItem = item.toString();

                if (strItem == null || strItem.isEmpty()) {
                    continue;
                }

                if (divider == null || result.length() == 0) {
                    result.append(strItem);
                } else {
                    result.append(divider).append(strItem);
                }
            }
        }

        return result.length() != 0 ? result.toString() : null;
    }

    @SafeVarargs
    public static <T> T firstNonNull(T... objects) {
        for (T obj : objects) {
            if (obj != null) {
                return obj;
            }
        }

        return null;
    }

    /**
     * Positive hash code generator.
     */
    public static int hashCode(Object... items) {
        if (items == null || items.length == 0) {
            return -1;
        }

        int hash = 0;

        for (Object item : items) {
            if (item != null) {
                hash = 31 * hash + item.hashCode();
            }
        }

        return Math.abs(hash);
    }

    /**
     * Positive hash code generator.
     */
    public static int hashCodeAny(Object... items) {
        if (items == null || items.length == 0) {
            return -1;
        }

        int hash = -1;

        for (Object item : items) {
            // Don't skip zero hash because or you'll broke Home section (id == 0)
            if (item != null && item.hashCode() != -1) {
                hash = 31 * hash + item.hashCode();
                break;
            }
        }

        return hash != -1 ? Math.abs(hash) : -1;
    }

    public static <T> boolean allNulls(List<T> items) {
        if (items == null || items.isEmpty()) {
            return true;
        }

        for (T item : items) {
            if (item != null) {
                return false;
            }
        }

        return true;
    }

    @SafeVarargs
    public static <T> boolean allNulls(T... items) {
        if (items == null) {
            return true;
        }

        for (T item : items) {
            if (item != null) {
                return false;
            }
        }

        return true;
    }
    
    public static <T> boolean anyNull(List<T> items) {
        if (items == null || items.isEmpty()) {
            return false;
        }

        for (T item : items) {
            if (item == null) {
                return true;
            }
        }

        return false;
    }

    @SafeVarargs
    public static <T> boolean anyNull(T... items) {
        if (items == null) {
            return false;
        }

        for (T item : items) {
            if (item == null) {
                return true;
            }
        }

        return false;
    }

    public interface Filter<T> {
        boolean test(T item);
    }

    /**
     * Predicate replacement function for devices with Android 6.0 and below.
     * @return removed items (if any) or null (if nothing removed)
     */
    @Nullable
    public static <T> List<T> removeIf(Collection<T> collection, Filter<T> filter) {
        if (collection == null || filter == null) {
            return null;
        }

        List<T> removed = null;
        try {
            for (T next : collection) {
                if (filter.test(next)) {
                    if (removed == null) {
                        removed = new ArrayList<>();
                    }
                    removed.add(next);
                }
            }
            if (removed != null) {
                collection.removeAll(removed);
            }
        } catch (UnsupportedOperationException e) { // read only collection
            removed = null;
            e.printStackTrace();
        }

        return removed;
    }

    public static <T> boolean containsIf(Collection<T> collection, Filter<T> filter) {
        if (collection == null || filter == null) {
            return false;
        }

        for (T next : collection) {
            if (filter.test(next)) {
                return true;
            }
        }

        return false;
    }

    public static <T> List<T> filter(Collection<T> collection, Filter<T> filter) {
        return filter(collection, filter, -1);
    }

    public static <T> List<T> filter(Collection<T> collection, Filter<T> filter, int limit) {
        if (collection == null || filter == null) {
            return null;
        }

        List<T> result = null;
        for (T next : collection) {
            if (filter.test(next)) {
                if (result == null) {
                    result = new ArrayList<>();
                }
                result.add(next);
            }
            limit--;
            if (limit == 0) {
                break;
            }
        }

        return result;
    }

    @Nullable
    public static <T> T findFirst(Collection<T> collection, Filter<T> filter) {
        if (collection == null || filter == null) {
            return null;
        }

        for (T next : collection) {
            if (filter.test(next)) {
                return next;
            }
        }

        return null;
    }

    @Nullable
    public static <T> T findLast(Collection<T> collection, Filter<T> filter) {
        if (collection == null || filter == null) {
            return null;
        }

        T result = null;

        for (T next : collection) {
            if (filter.test(next)) {
                result = next;
            }
        }

        return result;
    }

    public static <T> T get(Collection<T> collection, int index) {
        if (collection == null) {
            return null;
        }

        T result = null;
        int idx = 0;

        for (T item : collection) {
            if (idx == index) {
                result = item;
                break;
            }

            idx++;
        }

        return result;
    }

    public static <T> T get(Callable<T> callable) {
        T result = null;

        try {
            result = callable.call();
        } catch (Exception e) {
            Log.e(TAG, e.getMessage());
        }

        return result;
    }

    /**
     * Trim with respect of &nbsp; charater
     */
    public static String trim(String text) {
        if (text == null) {
            return null;
        }

        return text.replace("\u00a0", " ").trim(); // &nbsp;
    }

    public static int getRandomNumber(int min, int max) {
        return getRandom().nextInt((max - min) + 1) + min;
    }

    public static int getRandomNumber(int max) {
        return getRandom().nextInt(max);
    }

    public static Random getRandom() {
        if (sRandom == null) {
            sRandom = new Random();
        }

        return sRandom;
    }

    public static String join(CharSequence delim, CharSequence... elements) {
        if (delim == null || elements == null) {
            return null;
        }

        StringBuilder builder = new StringBuilder();

        for (CharSequence element : elements) {
            if (element == null || element.length() == 0) {
                continue;
            }

            if (builder.length() > 0) {
                builder.append(delim);
            }

            builder.append(element);
        }

        return builder.toString();
    }

    public interface Transform<T> {
        T run(T input);
    }

    public static <T> String join(CharSequence delim, List<T> elements, Transform<T> transform) {
        if (delim == null || elements == null) {
            return null;
        }

        StringBuilder builder = new StringBuilder();

        for (T element : elements) {
            if (element == null) {
                continue;
            }

            if (builder.length() > 0) {
                builder.append(delim);
            }

            builder.append(transform.run(element));
        }

        return builder.toString();
    }

    public static boolean isJUnitTest() {
        for (StackTraceElement element : Thread.currentThread().getStackTrace()) {
            if (element.getClassName().startsWith("org.junit.")) {
                return true;
            }
        }
        return false;
    }

    public static <T> T getNextValue(T[] valueList, T currentValue) {
        T nextState = valueList[0];
        boolean found = false;

        for (T state : valueList) {
            if (found) {
                nextState = state;
                break;
            }

            if (state.equals(currentValue)) {
                found = true;
            }
        }
        return nextState;
    }

    /**
     * Trim playlist if one exceeds max size
     */
    public static <T> List<T> createSafeLRUList(final int maxEntries) {
        return new CopyOnWriteArrayList<T>() {
            @Override
            public boolean add(T element) {
                if (contains(element)) {
                    remove(element);
                }

                if (size() > maxEntries) {
                    remove(0);
                }

                return super.add(element);
            }
        };
    }

    private static String normalize(String word) {
        if (word == null || word.isEmpty()) {
            return word;
        }

        return word.toLowerCase().replace("ё", "е");
    }

    public static <K, V> K getKey(Map<K, V> map, V value) {
        for (Entry<K, V> entry : map.entrySet()) {
            if (equals(entry.getValue(), value)) {
                return entry.getKey();
            }
        }

        return null;
    }

    public interface Mapper<F, T> {
        @Nullable T map(F from);
    }

    public static <F, T> List<T> map(List<F> input, Mapper<F, T> mapper) {
        if (input == null) {
            return null;
        }

        List<T> result = new ArrayList<T>(input.size());

        for (F item : input) {
            result.add(mapper.map(item));
        }

        return result;
    }

    public static boolean isNullOrEmpty(Collection<?> collection) {
        return collection == null || collection.isEmpty();
    }

    public static boolean containsIgnoreCase(@NonNull Collection<String> collection, String value) {
        if (value == null) {
            return false;
        }

        for (String item : collection) {
            if (value.equalsIgnoreCase(item)) {
                return true;
            }
        }

        return false;
    }
}
