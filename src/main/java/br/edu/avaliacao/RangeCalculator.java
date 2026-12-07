package br.edu.avaliacao;

import java.math.BigInteger;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.RecursiveTask;

/** Calcula os resultados de um intervalo, sequencialmente ou com ForkJoinPool. */
public final class RangeCalculator {
    private static final BigInteger ZERO = BigInteger.ZERO;

    private RangeCalculator() {}

    public static BigInteger calculate(String operation, long start, long end,
                                        String mode, ForkJoinPool pool) {
        if (start > end) return ZERO;
        boolean parallel = "parallel".equalsIgnoreCase(mode);
        long length = end - start + 1;
        int parallelism = pool == null ? 1 : pool.getParallelism();
        long threshold = Math.max(500L, length / Math.max(1, parallelism * 4L));

        switch (operation.toLowerCase()) {
            case "squares":
                if (parallel) return pool.invoke(new SumSquaresTask(start, end, threshold));
                return sumSquaresSequential(start, end);
            case "primes":
                long count = parallel
                        ? pool.invoke(new CountPrimesTask(start, end, threshold))
                        : countPrimesSequential(start, end);
                return BigInteger.valueOf(count);
            default:
                throw new IllegalArgumentException("Operação inválida: " + operation);
        }
    }

    private static BigInteger sumSquaresSequential(long start, long end) {
        BigInteger total = ZERO;
        for (long value = start; value <= end; value++) {
            BigInteger number = BigInteger.valueOf(value);
            total = total.add(number.multiply(number));
            if (value == Long.MAX_VALUE) break;
        }
        return total;
    }

    private static long countPrimesSequential(long start, long end) {
        long count = 0;
        for (long value = start; value <= end; value++) {
            if (isPrime(value)) count++;
            if (value == Long.MAX_VALUE) break;
        }
        return count;
    }

    /** Teste exato para os inteiros positivos do intervalo da atividade. */
    public static boolean isPrime(long value) {
        if (value < 2) return false;
        if (value == 2) return true;
        if ((value & 1L) == 0L) return false;
        for (long divisor = 3; divisor <= value / divisor; divisor += 2) {
            if (value % divisor == 0) return false;
        }
        return true;
    }

    private static final class SumSquaresTask extends RecursiveTask<BigInteger> {
        private static final long serialVersionUID = 1L;
        private final long start, end, threshold;
        SumSquaresTask(long start, long end, long threshold) {
            this.start = start; this.end = end; this.threshold = threshold;
        }
        @Override protected BigInteger compute() {
            if (end - start + 1 <= threshold) return sumSquaresSequential(start, end);
            long middle = start + (end - start) / 2;
            SumSquaresTask left = new SumSquaresTask(start, middle, threshold);
            SumSquaresTask right = new SumSquaresTask(middle + 1, end, threshold);
            left.fork();
            BigInteger rightResult = right.compute();
            return left.join().add(rightResult);
        }
    }

    private static final class CountPrimesTask extends RecursiveTask<Long> {
        private static final long serialVersionUID = 1L;
        private final long start, end, threshold;
        CountPrimesTask(long start, long end, long threshold) {
            this.start = start; this.end = end; this.threshold = threshold;
        }
        @Override protected Long compute() {
            if (end - start + 1 <= threshold) return countPrimesSequential(start, end);
            long middle = start + (end - start) / 2;
            CountPrimesTask left = new CountPrimesTask(start, middle, threshold);
            CountPrimesTask right = new CountPrimesTask(middle + 1, end, threshold);
            left.fork();
            long rightResult = right.compute();
            return left.join() + rightResult;
        }
    }
}
