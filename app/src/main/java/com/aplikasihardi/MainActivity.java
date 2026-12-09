package com.aplikasihardi;

class AngkotGame {
  constructor() {
    this.saldo = 10000;
    this.penumpang = [];
    this.kapasitas = 10;
    this.tarif = 5000;
    this.bensin = 100;
  }

  naikPenumpang(nama) {
    if (this.penumpang.length >= this.kapasitas) return "Angkot penuh!";
    this.penumpang.push(nama);
    return `${nama} naik. Total penumpang: ${this.penumpang.length}/${this.kapasitas}.`;
  }

  turunPenumpang(nama) {
    const idx = this.penumpang.indexOf(nama);
    if (idx === -1) return `${nama} tidak ada di angkot.`;
    this.penumpang.splice(idx, 1);
    this.saldo += this.tarif;
    return `${nama} turun, bayar Rp${this.tarif}. Saldo: Rp${this.saldo}.`;
  }

  jalan(jarakKm) {
    const pakaiBensin = jarakKm * 5;
    if (this.bensin < pakaiBensin) return "Bensin habis! Isi bensin dulu.";
    this.bensin -= pakaiBensin;
    return `Melaju ${jarakKm} km. Sisa bensin: ${this.bensin}%.`;
  }

  isiBensin(liter) {
    const biaya = liter * 10000;
    if (this.saldo < biaya) return "Saldo tidak cukup untuk isi bensin!";
    this.saldo -= biaya;
    this.bensin = Math.min(100, this.bensin + liter * 20);
    return `Isi ${liter}L bensin. Bensin: ${this.bensin}%, Saldo: Rp${this.saldo}.`;
  }
}

const game = new AngkotGame();
console.log(game.naikPenumpang("Budi"));
console.log(game.jalan(4));
console.log(game.turunPenumpang("Budi"));
