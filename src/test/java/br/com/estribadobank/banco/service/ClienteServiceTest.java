package br.com.estribadobank.banco.service;

import br.com.estribadobank.banco.Exception.ClienteException;
import br.com.estribadobank.banco.model.entity.Cliente;
import br.com.estribadobank.banco.model.entity.Conta;
import br.com.estribadobank.banco.model.entity.ContaCorrente;
import br.com.estribadobank.banco.model.entity.ContaPagamento;
import br.com.estribadobank.banco.repository.ClienteRepository;
import br.com.estribadobank.banco.repository.ContaRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ClienteServiceTest {

    @Mock
    private ContaRepository contaRepository;

    @Mock
    private ClienteRepository clienteRepository;

    @InjectMocks
    private ClienteService clienteService;

    private Cliente criarCliente(String cpf, BigDecimal renda) {
        return new Cliente(
                cpf,
                "Antonio Lucas",
                LocalDate.of(1998, 5, 10),
                "85999999999",
                "Rua das Flores, 123",
                renda,
                "antonio@estribadobank.com",
                "senhaSegura123"
        );
    }

    @Test
    void deveSelecionarContaCorrenteQuandoRendaMaiorQueLimiteMinimo() {
        Cliente cliente = criarCliente("123.456.789-01", new BigDecimal("2118.01"));

        Conta conta = clienteService.selecionarConta(cliente);

        assertInstanceOf(ContaCorrente.class, conta);
        assertEquals("Conta Corrente", conta.getTipoDeConta());
        assertEquals(0, new BigDecimal("317.7015").compareTo(conta.getLimite()));
    }

    @Test
    void deveSelecionarContaPagamentoQuandoRendaIgualAoLimiteMinimo() {
        Cliente cliente = criarCliente("123.456.789-02", new BigDecimal("2118.00"));

        Conta conta = clienteService.selecionarConta(cliente);

        assertInstanceOf(ContaPagamento.class, conta);
        assertEquals("Conta Pagamento", conta.getTipoDeConta());
        assertEquals(0, new BigDecimal("4999.99").compareTo(conta.getTransferenciaMaxima()));
    }

    @Test
    void deveSelecionarContaPagamentoQuandoRendaMenorQueLimiteMinimo() {
        Cliente cliente = criarCliente("123.456.789-03", new BigDecimal("1500.00"));

        Conta conta = clienteService.selecionarConta(cliente);

        assertInstanceOf(ContaPagamento.class, conta);
        assertEquals(0, BigDecimal.ZERO.compareTo(conta.getLimite()));
    }

    @Test
    void deveLancarExcecaoQuandoCpfJaCadastrado() {
        Cliente cliente = criarCliente("123.456.789-04", new BigDecimal("3000.00"));
        when(clienteRepository.existsByCpf("123.456.789-04")).thenReturn(true);

        assertThrows(ClienteException.ClienteJaExisteException.class,
                () -> clienteService.cadastrarCliente(cliente));

        verify(clienteRepository, never()).save(any());
        verify(contaRepository, never()).save(any());
    }

    @Test
    void deveCadastrarClienteECriarContaCorrespondente() {
        Cliente cliente = criarCliente("123.456.789-05", new BigDecimal("3500.00"));
        when(clienteRepository.existsByCpf("123.456.789-05")).thenReturn(false);
        when(clienteRepository.save(cliente)).thenReturn(cliente);

        Cliente resultado = clienteService.cadastrarCliente(cliente);

        assertSame(cliente, resultado);
        verify(clienteRepository).save(cliente);
        verify(contaRepository).save(any(ContaCorrente.class));
    }
}
