package com.baylorgenetics.core;

public class WilsonsTheorem {

	public static void main(String[] args) {
		for (int i = 1; i < 50; i++) {
			System.out.println(i + " " + isPrime(i));
		}
	}

	public static boolean isPrime(int n) {
		float result = (factorial(n - 1) + 1) / n;
		return true;
	}

	public static int factorial(int n) {
		int res = 1, i;
		for (i = 2; i <= n; i++)
			res *= i;
		return res;
	}
}
