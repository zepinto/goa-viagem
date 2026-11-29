# Audioguia GPS: Velha Goa e Fontainhas

Página web que toca uma história em português quando chegam a cada ponto.

## Ficheiros

- `index.html`: a aplicação (mapa, lista, GPS, áudio)
- `sw.js`: cache para funcionar offline
- `waypoints.json`: os 14 pontos do roteiro sugerido (pela ordem), os sítios fora do roteiro, coordenadas, raio e texto
- `generate_audio.py`: gera a narração `voz/<id>.mp3` com a ElevenLabs
- `make_music.py`: gera a música de fundo `musica/*.mp3` (ElevenLabs Music, instrumental goesa)
- `mix_audio.py`: junta voz e música em `audio/<id>.mp3`, que é o que a página e a app tocam
- `fotos/`: uma foto de cada ponto e de cada extra (Wikimedia Commons; autores e licenças em `fotos/CREDITOS.md`)
- `android/`: a app Android nativa (mesmos pontos e MP3, funciona com o ecrã bloqueado)

## 1. Gerar o áudio

A chave vem de `ELEVENLABS_API_KEY` ou de `~/.config/elevenlabs/api_key`.

```
python generate_audio.py --list-voices
python generate_audio.py --voice nJ5NFqyKb8kn9JBPmo6i   # Joana (pt-PT), modelo eleven_v4
python make_music.py                                    # tema, velha-goa, fontainhas
python mix_audio.py                                     # voz + música -> audio/
```

`--dry-run` mostra quantos caracteres vão ser gastos. `--only 03-sao-francisco --force`
regera um único ponto (depois `python mix_audio.py --only 03-sao-francisco`). Sem MP3, a
página e a app usam a voz do telemóvel como recurso.

A música: a introdução usa o `tema` (estilo mandó, guitarra e violino), os pontos de Velha Goa
a faixa `velha-goa` (harmónio, guitarra, violino, mais contemplativa) e os de Pangim a
`fontainhas` (dulpod/mandó, mais alegre). A música entra 3 s antes da voz, fica 17 dB abaixo
dela enquanto fala e volta no fim; tudo normalizado a -16 LUFS. `--bed-db` e `--lead-db`
mudam os níveis, `--no-music` deixa só a voz. Um ponto pode escolher outra faixa com o
campo `"music"` em `waypoints.json`.

## 2. Testar no portátil

```
python -m http.server 8000
```

Abrir `http://localhost:8000/?sim=1`, carregar em Começar e tocar no mapa dentro
de um círculo para simular a chegada.

## 3. Publicar

A localização só funciona em HTTPS. O mais simples é o GitHub Pages: criar um
repositório, enviar esta pasta (incluindo `audio/`) e ativar Pages no ramo principal.

## 4. No dia

1. Com Wi-Fi, abrir a página no telemóvel e carregar em **Guardar offline**.
2. Em Velha Goa, abrir a página, carregar em **Começar** e autorizar a localização.
3. Manter o ecrã ligado e a página à frente.

## Fotos e onde comer

Cada ponto tem foto (campos `photo` e `credit` em `waypoints.json`). Tocar no nome ou na foto
abre a ficha: foto, texto da história e botão para ouvir.

A secção `food` de `waypoints.json` tem:

- `audio`: "O que comer em Goa", narrado como os pontos (`13-onde-comer.mp3`), só toca à mão;
- `dishes`: 20 pratos e bebidas goesas, com onde os provar;
- `places`: 13 restaurantes, pastelarias e bares em Velha Goa e Pangim, com o que pedir,
  horário, morada e coordenadas (alfinetes 🍴 no mapa). Verificados como abertos em novembro de
  2026; os horários mudam, por isso telefonem antes de ir a Velha Goa. Por volta de 3 de
  dezembro (festa de São Francisco Xavier), Velha Goa enche e os restaurantes também.

## Roteiro sugerido

Os números seguem um roteiro de um dia: 1–3 Margão (Igreja do Espírito Santo, Casa dos Sete Telhados,
Jardim Municipal e Câmara); 4 Mangueshi; 5–10 Velha Goa (Bom Jesus, Sé, São
Francisco, Santa Catarina, São Caetano, Arco dos Vice-Reis); 11–14 Pangim (Imaculada Conceição, São Tomé,
Rua 31 de Janeiro, São Sebastião). O resto tem letras e fica em "Fora do roteiro": as ruínas de Santo
Agostinho e o Rosário (Monte Santo) e os sítios da secção seguinte; também tocam sozinhos se lá
passarem. A ordem é a de `points` em `waypoints.json`.

## Para além do património e choque cultural

A secção `extras` de `waypoints.json` tem 14 sítios que não são igrejas nem monumentos coloniais, com
letras A–N no mapa (círculos azuis): em Pangim, o mercado municipal, o cais do Mandovi (cruzeiros e
casinos), o templo de Maruti, Miramar, Dona Paula e a Kala Academy; nas ilhas do Mandovi, o ferry para
Divar e o santuário de aves de Chorão; em Ponda, os templos de Mangueshi e Shantadurga e uma quinta de
especiarias; no norte, os mercados de Mapusa, Arpora e Anjuna e as praias de Candolim a Baga; no sul,
Palolem. Cada um tem foto, história narrada (toca sozinha ao chegar, como os pontos), horário e preços
e dicas.

A secção `culture` tem "Choque cultural: o que vão estranhar" (`14-choque-cultural.mp3`, só toca à
mão) e um guia rápido com 20 conselhos: trânsito, abanar da cabeça, mão direita, roupa, água, táxis
(não há Uber em Goa), dinheiro (o UPI não serve a turistas), regatear, multas, 1961, palavras em
concani e as festas destes dias. Confirmado em novembro de 2026; o que não se conseguiu confirmar
(ferry de Divar, entrada de não hindus em Mangueshi, mercados no início da época) está dito nas
fichas.

## App Android

Descarregar o APK em [Releases](https://github.com/zepinto/goa-viagem/releases/latest) e instalar
(autorizar "instalar apps desconhecidas"). Ao carregar em **Começar**, a app pede a localização e
as notificações e fica num serviço em primeiro plano: o GPS e o áudio continuam com o telemóvel
bloqueado no bolso. Cada ponto é uma geofence (o círculo do mapa, raio de `waypoints.json`);
ao entrar num círculo com precisão melhor que 60 m o telemóvel vibra e toca a história. Se já
estiver a tocar outra, fica na fila. O áudio e os textos vão dentro do APK; só o mapa precisa
de rede (os mosaicos vistos ficam em cache).

**Simular** liga o modo de teste: tocar no mapa simula a posição.

Compilar (copia `waypoints.json` e `audio/*.mp3` da raiz para o APK):

```
cd android
./gradlew assembleRelease     # app/build/outputs/apk/release/app-release.apk
```

## Ajustar pontos

Os pontos com `"approx": true` têm coordenadas estimadas. Confirmem no mapa e
corrijam `lat`/`lon` em `waypoints.json` se o círculo não cair em cima do sítio, e
recompilem a app.
