#include <Keypad.h>
char keys[4][4] = {{'1','2','3','A'},{'4','5','6','B'},{'7','8','9','C'},{'*','0','#','D'}};
byte rowPins[4] = {22, 23, 24, 25};
byte colPins[4] = {26, 27, 28, 29};
Keypad keypad = Keypad(makeKeymap(keys), rowPins, colPins, 4, 4);
void setup() { Serial.begin(9600); }
void loop() { char k = keypad.getKey(); if (k) { Serial.print("key:"); Serial.println(k); } }
