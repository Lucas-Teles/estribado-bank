package br.com.estribadobank.banco.service;

import br.com.estribadobank.banco.Exception.ContaException;
import br.com.estribadobank.banco.model.entity.Cliente;
import br.com.estribadobank.banco.model.entity.Conta;
import br.com.estribadobank.banco.model.entity.ContaCorrente;
import br.com.estribadobank.banco.model.entity.ContaPagamento;
import br.com.estribadobank.banco.model.entity.Transacao;
import br.com.estribadobank.banco.repository.ClienteRepository;
import br.com.estribadobank.banco.repository.ContaRepository;
import br.com.estribadobank.banco.repository.TransacaoRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ContaServiceTest {

    @Mock
    private ContaRepository contaRepository;

    @Mock
    private ClienteRepository clienteRepository;

    @Mock
    private TransacaoRepository transacaoRepository;

    @InjectMocks
    private ContaService contaService;

    private Cliente criarClienteLogado(String cpf, BigDecimal renda) {
        Cliente cliente = new Cliente(
                cpf,
                "Maria Silva",
                LocalDate.of(1995, 3, 15),
                "85988888888",
                "Av Beira Mar, 500",
                renda,
                "maria@estribadobank.com",
                "senhaSegura123"
        );
        cliente.setId(UUID.randomUUID());
        cliente.setLogado(true);
        return cliente;
    }

    @Test
    void devePermitirTransferenciaComValorExatamenteIgualAoLimite() {
        Cliente origemCliente = criarClienteLogado("111.111.111-11", new BigDecimal("2000.00"));
        Cliente destinoCliente = criarClienteLogado("222.222.222-22", new BigDecimal("3000.00"));

        ContaPagamento origem = new ContaPagamento(origemCliente);
        origem.setId(UUID.randomUUID());
        origem.setSaldo(new BigDecimal("500.00"));
        origem.atualizarLimite();

        ContaCorrente destino = new ContaCorrente(destinoCliente);
        destino.setId(UUID.randomUUID());

        when(contaRepository.findById(origem.getId())).thenReturn(Optional.of(origem));
        when(contaRepository.findById(destino.getId())).thenReturn(Optional.of(destino));

        contaService.realizarTransferencia(origem.getId(), destino.getId(), new BigDecimal("500.00"));

        assertEquals(0, BigDecimal.ZERO.compareTo(origem.getSaldo()));
        assertEquals(0, new BigDecimal("500.00").compareTo(destino.getSaldo()));
        verify(transacaoRepository).save(any(Transacao.class));
        verify(contaRepository).save(origem);
        verify(contaRepository).save(destino);
    }

    @Test
    void deveRecusarTransferenciaAcimaDoTetoNaContaPagamento() {
        Cliente origemCliente = criarClienteLogado("111.111.111-12", new BigDecimal("2000.00"));
        Cliente destinoCliente = criarClienteLogado("222.222.222-23", new BigDecimal("3000.00"));

        ContaPagamento origem = new ContaPagamento(origemCliente);
        origem.setId(UUID.randomUUID());
        origem.setSaldo(new BigDecimal("6000.00"));
        origem.atualizarLimite();

        ContaCorrente destino = new ContaCorrente(destinoCliente);
        destino.setId(UUID.randomUUID());

        when(contaRepository.findById(origem.getId())).thenReturn(Optional.of(origem));
        when(contaRepository.findById(destino.getId())).thenReturn(Optional.of(destino));

        assertThrows(ContaException.ContaSemPermissaoException.class,
                () -> contaService.realizarTransferencia(origem.getId(), destino.getId(), new BigDecimal("5000.00")));

        verify(transacaoRepository, never()).save(any());
        verify(contaRepository, never()).save(any());
    }

    @Test
    void deveRecusarOperacoesComValorZeroOuNegativo() {
        UUID contaOrigem = UUID.randomUUID();
        UUID contaDestino = UUID.randomUUID();

        assertThrows(ContaException.ValorInvalidoException.class,
                () -> contaService.depositar(contaOrigem, BigDecimal.ZERO));
        assertThrows(ContaException.ValorInvalidoException.class,
                () -> contaService.realizarSaque(contaOrigem, new BigDecimal("-10.00")));
        assertThrows(ContaException.ValorInvalidoException.class,
                () -> contaService.realizarTransferencia(contaOrigem, contaDestino, BigDecimal.ZERO));
    }

    @Test
    void deveRecusarTransferenciaParaMesmaConta() {
        UUID mesmaConta = UUID.randomUUID();

        assertThrows(ContaException.TransferenciaParaMesmaContaException.class,
                () -> contaService.realizarTransferencia(mesmaConta, mesmaConta, new BigDecimal("100.00")));

        verifyNoInteractions(contaRepository, transacaoRepository);
    }

    @Test
    void deveCobrarTaxaAPartirDoQuintoSaqueNoMes() {
        Cliente cliente = criarClienteLogado("333.333.333-33", new BigDecimal("2000.00"));
        ContaPagamento conta = new ContaPagamento(cliente);
        conta.setId(UUID.randomUUID());
        conta.setSaldo(new BigDecimal("200.00"));
        conta.atualizarLimite();

        when(contaRepository.findById(conta.getId())).thenReturn(Optional.of(conta));

        List<Transacao> quatroSaquesAnteriores = Collections.nCopies(
                4, new Transacao(conta.getId(), "saque", LocalDateTime.now(), new BigDecimal("10.00")));
        when(transacaoRepository.findTransacaosByTipoDeTransferenciaContainingIgnoreCaseAndIdClienteAndDataDaTransacaoBetween(
                eq("saque"), eq(conta.getId()), any(LocalDateTime.class), any(LocalDateTime.class)))
                .thenReturn(quatroSaquesAnteriores);

        contaService.realizarSaque(conta.getId(), new BigDecimal("50.00"));

        assertEquals(0, new BigDecimal("143.50").compareTo(conta.getSaldo()));
        verify(contaRepository).save(conta);
    }

    @Test
    void deveRecusarCadastroDeChavePixJaUsadaPorOutraConta() {
        Cliente cliente1 = criarClienteLogado("444.444.444-44", new BigDecimal("3000.00"));
        Cliente cliente2 = criarClienteLogado("555.555.555-55", new BigDecimal("3000.00"));

        Conta conta1 = new ContaCorrente(cliente1);
        conta1.setId(UUID.randomUUID());

        Conta conta2 = new ContaCorrente(cliente2);
        conta2.setId(UUID.randomUUID());
        conta2.setChavePix("chave@estribado.com");

        when(contaRepository.findById(conta1.getId())).thenReturn(Optional.of(conta1));
        when(contaRepository.findByChavePix("chave@estribado.com")).thenReturn(conta2);

        assertThrows(ContaException.ChavePixJaCadastradaException.class,
                () -> contaService.cadastrarChavePix(conta1.getId(), "chave@estribado.com"));

        verify(contaRepository, never()).save(any());
    }
}
